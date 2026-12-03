#!/usr/bin/env python3
"""
Batch 1 Real Iraqi Curriculum & Exam Downloader + Extractor (PROMPT 09 Correction)
- Downloads real Ministry textbook PDFs and exam sheet images across all 7 active grades.
- Organizes files strictly under data/archive/<stage>/<grade>/<subject>/<year>/<round>/.
- Verifies binary headers (%PDF-, JPEG, PNG, WebP), SHA-256, deduplication, and dimensions.
- Runs Ghostscript PDF text & chapter extraction on downloaded textbooks.
- Updates backend/db/iraqi_education.db truthfully (clears stale local_paths for missing files,
  records real local files, TextbookChapters, and enqueues/audits real OcrJobs as NEEDS_REVIEW).
- Never fabricates questions, answers, or fake OCR results.
"""
from __future__ import annotations

import hashlib
import json
import os
import re
import sqlite3
import ssl
import subprocess
import sys
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

from backend.db_init import (
    REAL_DB_PATH,
    detect_grade_branch,
    detect_round_code,
    detect_subject_code,
)
from backend.ocr_pipeline import (
    enqueue_ocr_job,
    inspect_image_dimensions,
    run_ocr_on_job,
)

ROOT = Path(__file__).resolve().parent.parent
ARCHIVE_DIR = ROOT / "data" / "archive"
SSL_CTX = ssl.create_default_context()
SSL_CTX.check_hostname = False
SSL_CTX.verify_mode = ssl.CERT_NONE
HEADERS = {
    "User-Agent": "Mozilla/5.0 (X11; Linux x86_64) IraqiEduCollector/1.0",
    "Accept": "*/*",
}

STAGE_FOR_GRADE = {
    "G06_PRI": "PRIMARY",
    "G01_INT": "INTERMEDIATE",
    "G02_INT": "INTERMEDIATE",
    "G03_INT": "INTERMEDIATE",
    "G04_PRE": "PREPARATORY",
    "G05_PRE": "PREPARATORY",
    "G06_PRE": "PREPARATORY",
}


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def reverse_visual_rtl_line(line: str) -> str:
    s = re.sub(r"\s+", " ", line).strip()
    if not s:
        return ""
    if re.search(r"[\u0600-\u06FF]", s):
        rev_tokens = []
        for tok in reversed(s.split(" ")):
            if re.search(r"[\u0600-\u06FF]", tok) and not re.search(r"[A-Za-z]", tok):
                rev_tokens.append(tok[::-1])
            else:
                rev_tokens.append(tok)
        return " ".join(rev_tokens)
    return s


def count_pdf_pages_gs(pdf_path: Path) -> int | None:
    try:
        proc = subprocess.run(
            [
                "gs", "-q", "-dNODISPLAY", "-dNOSAFER",
                "-c", f"({pdf_path.as_posix()}) (r) file runpdfbegin pdfpagecount = quit",
            ],
            capture_output=True,
            text=True,
            timeout=20,
        )
        out = (proc.stdout or "").strip()
        return int(out) if out.isdigit() else None
    except Exception:
        return None


def extract_pdf_text_gs(pdf_path: Path, first_page: int = 1, last_page: int = 10) -> list[str]:
    try:
        proc = subprocess.run(
            [
                "gs", "-q", "-dNOPAUSE", "-dBATCH",
                f"-dFirstPage={first_page}",
                f"-dLastPage={last_page}",
                "-sDEVICE=txtwrite",
                "-sOutputFile=-",
                pdf_path.as_posix(),
            ],
            capture_output=True,
            text=True,
            timeout=35,
        )
        lines = [reverse_visual_rtl_line(l) for l in (proc.stdout or "").splitlines()]
        return [l for l in lines if len(l) >= 3]
    except Exception:
        return []


def detect_binary_kind(data: bytes) -> str | None:
    if data.startswith(b"%PDF-"):
        return "pdf"
    if data.startswith(b"\xff\xd8"):
        return "jpg"
    if data.startswith(b"\x89PNG\r\n\x1a\n"):
        return "png"
    if len(data) >= 12 and data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return "webp"
    return None


def fetch_url_bytes(url: str, timeout: int = 25, max_bytes: int = 35 * 1024 * 1024) -> tuple[bytes | None, str | None]:
    if not url:
        return None, "Empty URL"
    try:
        req = urllib.request.Request(url, headers=HEADERS)
        with urllib.request.urlopen(req, timeout=timeout, context=SSL_CTX) as resp:
            status = getattr(resp, "status", 200)
            if status >= 400:
                return None, f"HTTP {status}"
            data = resp.read(max_bytes + 1)
            if len(data) > max_bytes:
                return None, f"Exceeded size cap ({max_bytes} bytes)"
            # Handle Google Drive virus scan HTML redirect when confirm token present
            if data.lstrip().startswith(b"<") and b"drive.google.com" in url.encode() or (
                b"confirm=" in data[:4096] and b"<!DOCTYPE html" in data[:200]
            ):
                html = data.decode("utf-8", errors="ignore")
                m = re.search(r'name="confirm"\s+value="([^"]+)"', html) or re.search(r'confirm=([0-9A-Za-z_-]+)', html)
                if m and "drive.google.com" in url:
                    sep = "&" if "?" in url else "?"
                    req2 = urllib.request.Request(f"{url}{sep}confirm={m.group(1)}", headers=HEADERS)
                    with urllib.request.urlopen(req2, timeout=timeout, context=SSL_CTX) as resp2:
                        data = resp2.read(max_bytes + 1)
            return data, None
    except urllib.error.HTTPError as e:
        return None, f"HTTP {e.code}: {e.reason}"
    except Exception as e:
        return None, f"{type(e).__name__}: {e}"


def select_batch1_textbooks(catalog_items: list[dict], per_grade: int = 3) -> list[dict]:
    chosen: list[dict] = []
    by_grade: dict[str, list[dict]] = {}
    for item in catalog_items:
        if item.get("duplicate_of"):
            continue
        url = item.get("download_url")
        if not url:
            continue
        by_grade.setdefault(item["grade_code"], []).append(item)
    for gcode in ["G06_PRI", "G01_INT", "G02_INT", "G03_INT", "G04_PRE", "G05_PRE", "G06_PRE"]:
        candidates = by_grade.get(gcode, [])
        # Prioritize smaller or core verified PDFs first so Batch 1 stays crisp and fast
        candidates.sort(key=lambda x: ((x.get("file_verification") or {}).get("size_bytes") or 10_000_000))
        chosen.extend(candidates[:per_grade])
    return chosen


def select_batch1_qus_exams(items: list[dict], per_grade: int = 4) -> list[dict]:
    counts: dict[str, int] = {}
    chosen: list[dict] = []
    # Cover ministerial, final, midyear, monthly across all 7 active grades
    for item in items:
        gcode, _ = detect_grade_branch((item.get("grade_ar") or "") + " " + (item.get("title_ar") or "") + " " + item.get("slug", ""))
        if gcode not in STAGE_FOR_GRADE:
            continue
        if not (item.get("image_urls") or []):
            continue
        if counts.get(gcode, 0) >= per_grade:
            continue
        counts[gcode] = counts.get(gcode, 0) + 1
        chosen.append(item)
    return chosen


def select_batch1_aselatna(items: list[dict], max_items: int = 10) -> list[dict]:
    chosen: list[dict] = []
    seen_years: set[int] = set()
    for item in items:
        yr = item.get("year")
        imgs = item.get("image_urls") or []
        txt = (item.get("title_ar") or "") + " " + " ".join(item.get("labels", []))
        gcode, _ = detect_grade_branch(txt)
        if not imgs or gcode not in STAGE_FOR_GRADE:
            continue
        if yr and yr not in seen_years and 2017 <= yr <= 2025:
            seen_years.add(yr)
            chosen.append(item)
        if len(chosen) >= max_items:
            break
    return chosen


def extract_iraqedu_posts(items: list[dict], max_posts: int = 5) -> tuple[list[dict], list[dict]]:
    tasks: list[dict] = []
    failures: list[dict] = []
    checked = 0
    for item in items:
        if checked >= max_posts:
            break
        yr = item.get("year") or 0
        if yr < 2016 or yr > 2025:
            continue
        checked += 1
        url = item.get("source_url")
        raw, err = fetch_url_bytes(url, timeout=15, max_bytes=2 * 1024 * 1024)
        if err or not raw:
            failures.append({"source": "iraqedu.net", "id": item["id"], "url": url, "reason": err or "empty"})
            continue
        html = raw.decode("utf-8", errors="ignore")
        media = list(dict.fromkeys(re.findall(r"https://iraqedu\.net/wp-content/uploads/[^\s\"'<>]+?\.(?:jpg|jpeg|png|webp|pdf)", html, re.I)))
        if not media:
            has_tg = "t.me/" in html
            failures.append({
                "source": "iraqedu.net",
                "id": item["id"],
                "url": url,
                "reason": "Direct files gated behind Telegram bot (no direct wp-content PDF/image)" if has_tg else "No direct exam media found on post",
            })
            continue
        gcode, _ = detect_grade_branch(item.get("title_ar") or "")
        gcode = gcode or "G06_PRE"
        scode = detect_subject_code(item.get("title_ar") or "")
        rcode = detect_round_code(item.get("title_ar") or "")
        tasks.append({
            "external_ref": item["id"],
            "stage_code": STAGE_FOR_GRADE.get(gcode, "PREPARATORY"),
            "grade_code": gcode,
            "subject_code": scode,
            "year": str(yr),
            "round_code": rcode,
            "title_ar": item.get("title_ar"),
            "source_name": item.get("source_name"),
            "source_page_url": url,
            "urls": media[:4],
        })
    return tasks, failures


def run_batch1() -> dict[str, Any]:
    os.makedirs(ARCHIVE_DIR, exist_ok=True)
    os.makedirs(ROOT / "data" / "processed", exist_ok=True)
    os.makedirs(ROOT / "data" / "reports", exist_ok=True)

    with open(ROOT / "data" / "catalog" / "textbooks_catalog.json", "r", encoding="utf-8") as f:
        tb_catalog = json.load(f)["items"]
    with open(ROOT / "data" / "catalog" / "qus_exams_catalog.json", "r", encoding="utf-8") as f:
        qus_catalog = json.load(f)["items"]
    with open(ROOT / "data" / "catalog" / "aselatna_ministerial.json", "r", encoding="utf-8") as f:
        ase_catalog = json.load(f)["items"]
    with open(ROOT / "data" / "catalog" / "iraqedu_solutions_and_reviews.json", "r", encoding="utf-8") as f:
        iqe_catalog = json.load(f)["ministerial_with_solutions"]

    failures: list[dict[str, Any]] = []
    downloaded_textbooks: list[dict[str, Any]] = []
    downloaded_exam_files: list[dict[str, Any]] = []
    seen_sha256: dict[str, str] = {}

    # 1. Batch 1 Textbooks (21 PDFs across all 7 grades)
    selected_tbs = select_batch1_textbooks(tb_catalog, per_grade=3)

    def _download_tb(item: dict) -> dict[str, Any]:
        gcode = item["grade_code"]
        stage = STAGE_FOR_GRADE[gcode]
        scode = detect_subject_code((item.get("subject_label") or "") + " " + (item.get("book_title_ar") or ""))
        yr = str(item.get("edition_year") or 2026)
        url = item["download_url"]
        dest_dir = ARCHIVE_DIR / stage / gcode / scode / yr / "TEXTBOOK"
        dest_dir.mkdir(parents=True, exist_ok=True)
        fname = f"{item['id']}.pdf"
        dest = dest_dir / fname

        if dest.exists() and dest.stat().st_size > 1024:
            data = dest.read_bytes()
            kind = detect_binary_kind(data)
            if kind == "pdf":
                return {"ok": True, "item": item, "path": dest, "data": data, "scode": scode, "stage": stage, "year": yr}

        data, err = fetch_url_bytes(url, timeout=30, max_bytes=35 * 1024 * 1024)
        if err or not data:
            return {"ok": False, "source": "textbooks_catalog", "id": item["id"], "url": url, "reason": err or "Empty payload"}
        kind = detect_binary_kind(data)
        if kind != "pdf":
            return {"ok": False, "source": "textbooks_catalog", "id": item["id"], "url": url, "reason": f"Non-PDF response (detected={kind or 'html/unknown'})"}
        dest.write_bytes(data)
        return {"ok": True, "item": item, "path": dest, "data": data, "scode": scode, "stage": stage, "year": yr}

    print(f"[Batch 1] Downloading {len(selected_tbs)} textbooks across 7 grades...")
    with ThreadPoolExecutor(max_workers=6) as pool:
        futs = [pool.submit(_download_tb, it) for it in selected_tbs]
        for fut in as_completed(futs):
            res = fut.result()
            if not res["ok"]:
                failures.append({k: v for k, v in res.items() if k != "ok"})
                continue
            item = res["item"]
            dest: Path = res["path"]
            data: bytes = res["data"]
            digest = sha256_bytes(data)
            dup_of = seen_sha256.get(digest)
            if not dup_of:
                seen_sha256[digest] = str(dest.relative_to(ROOT))
            rel_path = str(dest.relative_to(ROOT))
            page_count = count_pdf_pages_gs(dest)
            toc_lines = extract_pdf_text_gs(dest, 1, 10)
            chapters = [
                l for l in toc_lines
                if any(k in l for k in ["الفصل", "الوحدة", "الباب", "المحتويات", "الفهرس", "الدرس"])
            ][:20]
            downloaded_textbooks.append({
                "external_ref": item["id"],
                "stage_code": res["stage"],
                "grade_code": item["grade_code"],
                "subject_code": res["scode"],
                "edition_year": int(res["year"]),
                "title_ar": item.get("book_title_ar"),
                "source_name": item.get("source_name"),
                "source_url": item.get("download_url"),
                "source_page_url": item.get("source_page_url"),
                "local_path": rel_path,
                "size_bytes": len(data),
                "sha256": digest,
                "duplicate_of": dup_of,
                "page_count": page_count,
                "extracted_sample": "\n".join(toc_lines[:25])[:1500],
                "detected_chapters": chapters,
            })

    # 2. Batch 1 Exam Papers (QUS + Aselatna + IraqEdu)
    exam_jobs_meta: list[dict[str, Any]] = []
    for item in select_batch1_qus_exams(qus_catalog, per_grade=4):
        txt = (item.get("grade_ar") or "") + " " + (item.get("title_ar") or "") + " " + item.get("slug", "")
        gcode, _ = detect_grade_branch(txt)
        scode = detect_subject_code((item.get("subject_ar") or "") + " " + (item.get("title_ar") or ""))
        rcode = detect_round_code((item.get("round_ar") or "") + " " + item.get("slug", ""))
        yr = str(item.get("year") or "UNKNOWN")
        exam_jobs_meta.append({
            "external_ref": "QUS-" + item["slug"],
            "stage_code": STAGE_FOR_GRADE.get(gcode or "G06_PRE", "PREPARATORY"),
            "grade_code": gcode or "G06_PRE",
            "subject_code": scode,
            "year": yr,
            "round_code": rcode,
            "title_ar": item.get("title_ar"),
            "source_name": item.get("source_name"),
            "source_page_url": item.get("url"),
            "urls": (item.get("image_urls") or [])[:4],
        })

    for item in select_batch1_aselatna(ase_catalog, max_items=10):
        txt = (item.get("title_ar") or "") + " " + " ".join(item.get("labels", []))
        gcode, _ = detect_grade_branch(txt)
        scode = detect_subject_code(txt)
        rcode = detect_round_code(txt)
        yr = str(item.get("year") or "UNKNOWN")
        exam_jobs_meta.append({
            "external_ref": "ASE-" + str(item["id"]),
            "stage_code": STAGE_FOR_GRADE.get(gcode or "G06_PRE", "PREPARATORY"),
            "grade_code": gcode or "G06_PRE",
            "subject_code": scode,
            "year": yr,
            "round_code": rcode,
            "title_ar": item.get("title_ar"),
            "source_name": item.get("source_name"),
            "source_page_url": item.get("source_url"),
            "urls": (item.get("image_urls") or [])[:4],
        })

    iqe_tasks, iqe_failures = extract_iraqedu_posts(iqe_catalog, max_posts=5)
    exam_jobs_meta.extend(iqe_tasks)
    failures.extend(iqe_failures)

    page_download_tasks: list[tuple[dict, int, str]] = []
    for meta in exam_jobs_meta:
        for idx, u in enumerate(meta["urls"], start=1):
            page_download_tasks.append((meta, idx, u))

    def _download_exam_asset(task: tuple[dict, int, str]) -> dict[str, Any]:
        meta, idx, u = task
        dest_dir = (
            ARCHIVE_DIR
            / meta["stage_code"]
            / meta["grade_code"]
            / meta["subject_code"]
            / meta["year"]
            / meta["round_code"]
        )
        dest_dir.mkdir(parents=True, exist_ok=True)
        data, err = fetch_url_bytes(u, timeout=20, max_bytes=15 * 1024 * 1024)
        if err or not data:
            return {"ok": False, "source": meta["source_name"], "id": meta["external_ref"], "url": u, "reason": err or "Empty payload"}
        kind = detect_binary_kind(data)
        if not kind:
            return {"ok": False, "source": meta["source_name"], "id": meta["external_ref"], "url": u, "reason": "Unsupported/HTML content"}
        safe_id = re.sub(r"[^A-Za-z0-9_-]", "_", meta["external_ref"])
        dest = dest_dir / f"{safe_id}_p{idx}.{kind}"
        dest.write_bytes(data)
        return {"ok": True, "meta": meta, "page_idx": idx, "url": u, "path": dest, "data": data, "kind": kind}

    print(f"[Batch 1] Downloading {len(page_download_tasks)} exam pages across {len(exam_jobs_meta)} exam papers...")
    with ThreadPoolExecutor(max_workers=8) as pool:
        futs = [pool.submit(_download_exam_asset, t) for t in page_download_tasks]
        for fut in as_completed(futs):
            res = fut.result()
            if not res["ok"]:
                failures.append({k: v for k, v in res.items() if k != "ok"})
                continue
            dest: Path = res["path"]
            data: bytes = res["data"]
            meta = res["meta"]
            digest = sha256_bytes(data)
            dup_of = seen_sha256.get(digest)
            if not dup_of:
                seen_sha256[digest] = str(dest.relative_to(ROOT))
            w, h = inspect_image_dimensions(dest) if res["kind"] != "pdf" else (None, None)
            downloaded_exam_files.append({
                "external_ref": meta["external_ref"],
                "page_index": res["page_idx"],
                "stage_code": meta["stage_code"],
                "grade_code": meta["grade_code"],
                "subject_code": meta["subject_code"],
                "year": meta["year"],
                "round_code": meta["round_code"],
                "title_ar": meta["title_ar"],
                "source_name": meta["source_name"],
                "source_page_url": meta["source_page_url"],
                "original_url": res["url"],
                "local_path": str(dest.relative_to(ROOT)),
                "file_kind": res["kind"],
                "size_bytes": len(data),
                "sha256": digest,
                "duplicate_of": dup_of,
                "width": w,
                "height": h,
            })

    # 3. Reconcile & Update SQLite Database Truthfully (backend/db/iraqi_education.db)
    conn = sqlite3.connect(str(ROOT / REAL_DB_PATH))
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys = ON;")

    # Clear any stale local_path in Textbooks pointing to missing files on disk
    tb_rows = conn.execute("SELECT id, local_path FROM Textbooks WHERE local_path IS NOT NULL AND local_path != ''").fetchall()
    cleared_stale_tb = 0
    for r in tb_rows:
        if not (ROOT / r["local_path"]).exists():
            conn.execute("UPDATE Textbooks SET local_path = NULL, sha256 = NULL, page_count = NULL WHERE id = ?", (r["id"],))
            cleared_stale_tb += 1

    # Update downloaded textbooks + extracted chapters
    chapters_inserted = 0
    for tb in downloaded_textbooks:
        row = conn.execute("SELECT id FROM Textbooks WHERE external_ref = ?", (tb["external_ref"],)).fetchone()
        if row:
            tb_id = row["id"]
            conn.execute(
                """
                UPDATE Textbooks
                SET local_path = ?, file_size_bytes = ?, sha256 = ?, page_count = ?, verification_level = 'SOURCE_ATTACHED'
                WHERE id = ?
                """,
                (tb["local_path"], tb["size_bytes"], tb["sha256"], tb["page_count"], tb_id),
            )
            existing_ch = conn.execute("SELECT COUNT(*) FROM TextbookChapters WHERE textbook_id = ?", (tb_id,)).fetchone()[0]
            if existing_ch == 0 and tb["detected_chapters"]:
                for idx, ch_title in enumerate(tb["detected_chapters"][:12], start=1):
                    conn.execute(
                        "INSERT INTO TextbookChapters(textbook_id, chapter_number, title_ar) VALUES (?, ?, ?)",
                        (tb_id, idx, ch_title[:180]),
                    )
                    chapters_inserted += 1

    # Enqueue real downloaded exam pages into OcrJobs (without duplicating existing source_path) and audit them
    ocr_enqueued = 0
    for ef in downloaded_exam_files:
        if ef["duplicate_of"]:
            continue
        existing = conn.execute("SELECT id FROM OcrJobs WHERE source_path = ?", (ef["local_path"],)).fetchone()
        if existing:
            continue
        ex_row = conn.execute("SELECT id FROM Exams WHERE external_ref = ?", (ef["external_ref"],)).fetchone()
        exam_id = ex_row["id"] if ex_row else None
        job = enqueue_ocr_job(conn, source_path=ef["local_path"], exam_id=exam_id, engine="tesseract-ara")
        run_ocr_on_job(conn, int(job["id"]))
        ocr_enqueued += 1

    conn.commit()

    # Read actual SQLite DB verification counts
    db_counts = {
        "textbooks_catalog_rows": conn.execute("SELECT COUNT(*) FROM Textbooks").fetchone()[0],
        "textbooks_verified_on_disk": conn.execute("SELECT COUNT(*) FROM Textbooks WHERE local_path IS NOT NULL AND local_path != ''").fetchone()[0],
        "textbook_chapters_extracted": conn.execute("SELECT COUNT(*) FROM TextbookChapters").fetchone()[0],
        "exams_catalog_rows": conn.execute("SELECT COUNT(*) FROM Exams").fetchone()[0],
        "ocr_jobs_total": conn.execute("SELECT COUNT(*) FROM OcrJobs").fetchone()[0],
        "ocr_jobs_needs_review": conn.execute("SELECT COUNT(*) FROM OcrJobs WHERE status = 'NEEDS_REVIEW'").fetchone()[0],
        "questions_extracted": conn.execute("SELECT COUNT(*) FROM Questions").fetchone()[0],
        "answers_count": conn.execute("SELECT COUNT(*) FROM Answers").fetchone()[0],
        "questions_published": conn.execute("SELECT COUNT(*) FROM Questions WHERE verification_level = 'OFFICIAL_VERIFIED'").fetchone()[0],
    }
    conn.close()

    # Save structured processed artifacts and verification report
    with open(ROOT / "data" / "processed" / "batch1_textbook_extractions.json", "w", encoding="utf-8") as f:
        json.dump({"generated_at": datetime.now(timezone.utc).isoformat(), "items": downloaded_textbooks}, f, ensure_ascii=False, indent=2)

    with open(ROOT / "data" / "processed" / "batch1_exam_downloads_manifest.json", "w", encoding="utf-8") as f:
        json.dump({"generated_at": datetime.now(timezone.utc).isoformat(), "items": downloaded_exam_files}, f, ensure_ascii=False, indent=2)

    with open(ROOT / "data" / "reports" / "batch1_download_failures.json", "w", encoding="utf-8") as f:
        json.dump({"generated_at": datetime.now(timezone.utc).isoformat(), "total_failures": len(failures), "items": failures}, f, ensure_ascii=False, indent=2)

    distinct_exam_papers_downloaded = len({x["external_ref"] for x in downloaded_exam_files})
    duplicate_files = [x for x in (downloaded_textbooks + downloaded_exam_files) if x.get("duplicate_of")]

    report = {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "batch": "BATCH_1",
        "catalog_records_found": {
            "textbooks_catalog": len(tb_catalog),
            "qus_exams_catalog": len(qus_catalog),
            "aselatna_ministerial": len(ase_catalog),
            "iraqedu_ministerial_with_solutions": len(iqe_catalog),
        },
        "batch1_attempted": {
            "textbooks_attempted": len(selected_tbs),
            "exam_papers_attempted": len(exam_jobs_meta),
            "exam_page_urls_attempted": len(page_download_tasks),
        },
        "batch1_downloaded_on_disk": {
            "textbooks_downloaded_this_batch": len(downloaded_textbooks),
            "exam_papers_downloaded_this_batch": distinct_exam_papers_downloaded,
            "exam_page_files_downloaded_this_batch": len(downloaded_exam_files),
            "duplicate_files_detected_by_sha256": len(duplicate_files),
            "failures_logged": len(failures),
            "cleared_stale_missing_textbook_paths": cleared_stale_tb,
            "chapters_inserted_from_pdf": chapters_inserted,
            "ocr_jobs_enqueued_and_audited": ocr_enqueued,
        },
        "database_verified_counts": db_counts,
        "tooling_capabilities": {
            "internet_https": True,
            "database_engine": "SQLite (backend/db/iraqi_education.db — PostgreSQL/psql not present in project)",
            "pdf_extractor": "Ghostscript txtwrite (/usr/bin/gs)",
            "image_ocr_engine": "NOT_INSTALLED (tesseract binary missing; images verified for SHA-256 + dimensions and queued as NEEDS_REVIEW)",
        },
    }
    with open(ROOT / "data" / "reports" / "batch1_verification_report.json", "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=2)

    return report


if __name__ == "__main__":
    res = run_batch1()
    print(json.dumps(res, ensure_ascii=False, indent=2))
