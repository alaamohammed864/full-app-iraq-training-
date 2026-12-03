#!/usr/bin/env python3
"""
Online SQLite Backup & Verified Restore System (PROMPT 02)
Uses sqlite3 Connection.backup() for crash-consistent snapshots + SHA-256 verification.
"""
import gzip
import hashlib
import json
import os
import shutil
import sqlite3
from datetime import datetime, timezone


def safe_resolve_inside(base_dir: str, candidate_path: str) -> str:
    base_real = os.path.realpath(base_dir)
    target_real = os.path.realpath(candidate_path)
    if target_real != base_real and not target_real.startswith(base_real + os.sep):
        raise ValueError("Backup path escapes allowed directory")
    return target_real


def create_backup(db_path: str, backup_dir: str = "backend/backups", compress: bool = True) -> dict:
    os.makedirs(backup_dir, exist_ok=True)
    stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    raw_name = f"iraqi_edu_backup_{stamp}.db"
    raw_dest = safe_resolve_inside(backup_dir, os.path.join(backup_dir, raw_name))

    src = sqlite3.connect(db_path)
    dst = sqlite3.connect(raw_dest)
    try:
        src.backup(dst)
    finally:
        dst.close()
        src.close()

    # Verify SQLite integrity before finalizing
    vconn = sqlite3.connect(raw_dest)
    integrity = vconn.execute("PRAGMA integrity_check;").fetchone()[0]
    vconn.close()
    if integrity != "ok":
        os.remove(raw_dest)
        raise RuntimeError(f"Backup integrity check failed: {integrity}")

    final_path = raw_dest
    if compress:
        gz_path = raw_dest + ".gz"
        with open(raw_dest, "rb") as f_in, gzip.open(gz_path, "wb") as f_out:
            shutil.copyfileobj(f_in, f_out)
        os.remove(raw_dest)
        final_path = gz_path

    h = hashlib.sha256()
    with open(final_path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    digest = h.hexdigest()

    meta = {
        "backup_file": os.path.basename(final_path),
        "path": final_path,
        "sha256": digest,
        "size_bytes": os.path.getsize(final_path),
        "integrity_check": integrity,
        "created_at": datetime.now(timezone.utc).isoformat(),
    }
    with open(final_path + ".meta.json", "w", encoding="utf-8") as mf:
        json.dump(meta, mf, ensure_ascii=False, indent=2)
    return meta


def list_backups(backup_dir: str = "backend/backups") -> list[dict]:
    if not os.path.exists(backup_dir):
        return []
    out = []
    for fn in sorted(os.listdir(backup_dir), reverse=True):
        if fn.endswith(".meta.json"):
            with open(os.path.join(backup_dir, fn), "r", encoding="utf-8") as f:
                out.append(json.load(f))
    return out


def verify_and_restore(backup_filename: str, target_db_path: str, backup_dir: str = "backend/backups") -> dict:
    backup_path = safe_resolve_inside(backup_dir, os.path.join(backup_dir, os.path.basename(backup_filename)))
    meta_path = backup_path + ".meta.json"
    if not os.path.exists(backup_path) or not os.path.exists(meta_path):
        raise FileNotFoundError("Backup or metadata file not found")

    with open(meta_path, "r", encoding="utf-8") as f:
        meta = json.load(f)

    h = hashlib.sha256()
    with open(backup_path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    if h.hexdigest() != meta["sha256"]:
        raise ValueError("Backup SHA-256 checksum mismatch")

    temp_db = target_db_path + ".restoring"
    if backup_path.endswith(".gz"):
        with gzip.open(backup_path, "rb") as f_in, open(temp_db, "wb") as f_out:
            shutil.copyfileobj(f_in, f_out)
    else:
        shutil.copy2(backup_path, temp_db)

    vconn = sqlite3.connect(temp_db)
    integrity = vconn.execute("PRAGMA integrity_check;").fetchone()[0]
    vconn.close()
    if integrity != "ok":
        os.remove(temp_db)
        raise RuntimeError("Restored DB failed integrity check")

    os.replace(temp_db, target_db_path)
    return {"restored": True, "target_db": target_db_path, "verified_sha256": meta["sha256"]}
