#!/usr/bin/env python3
"""
Automated OCR & Technical Asset Ingestion Pipeline for Iraqi Education Platform.
Processes ministerial exam images/PDFs into structured NEEDS_REVIEW drafts without
fabricating official model answers (is_official_model_answer always starts at 0).
"""

from __future__ import annotations

import argparse
import hashlib
import secrets
import shutil
import sqlite3
import struct
import subprocess
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from backend.db_init import normalize_arabic

ROOT_DIR = Path(__file__).resolve().parent.parent
DEFAULT_DB_PATH = ROOT_DIR / "backend" / "db" / "iraqi_education.db"

SUPPORTED_IMAGE_EXTS = {".png", ".jpg", ".jpeg", ".webp"}
SUPPORTED_DOC_EXTS = {".pdf"}


def utc_now() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M:%S")


def compute_file_sha256(file_path: Path) -> str:
    digest = hashlib.sha256()
    with file_path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def inspect_image_dimensions(file_path: Path) -> tuple[int | None, int | None]:
    """Pure-Python header parser for PNG, JPEG, and WebP dimensions."""
    if not file_path.exists() or not file_path.is_file():
        return None, None
    ext = file_path.suffix.lower()
    try:
        data = file_path.read_bytes()
        if ext == ".png" and len(data) >= 24 and data[:8] == b"\x89PNG\r\n\x1a\n":
            w, h = struct.unpack(">II", data[16:24])
            return w, h
        if ext in {".jpg", ".jpeg"} and len(data) >= 4 and data[:2] == b"\xff\xd8":
            idx = 2
            while idx + 9 < len(data):
                if data[idx] != 0xFF:
                    idx += 1
                    continue
                marker = data[idx + 1]
                if marker in {0xC0, 0xC1, 0xC2, 0xC3, 0xC5, 0xC6, 0xC7, 0xC9, 0xCA, 0xCB, 0xCD, 0xCE, 0xCF}:
                    h, w = struct.unpack(">HH", data[idx + 5 : idx + 9])
                    return w, h
                if idx + 4 > len(data):
                    break
                seg_len = struct.unpack(">H", data[idx + 2 : idx + 4])[0]
                if seg_len < 2:
                    break
                idx += 2 + seg_len
        if ext == ".webp" and len(data) >= 30 and data[:4] == b"RIFF" and data[8:12] == b"WEBP":
            chunk = data[12:16]
            if chunk == b"VP8X" and len(data) >= 30:
                w = 1 + int.from_bytes(data[24:27], "little")
                h = 1 + int.from_bytes(data[27:30], "little")
                return w, h
            if chunk == b"VP8 " and len(data) >= 30:
                w, h = struct.unpack("<HH", data[26:30])
                return w & 0x3FFF, h & 0x3FFF
            if chunk == b"VP8L" and len(data) >= 25:
                b0, b1, b2, b3 = data[21:25]
                w = 1 + (((b1 & 0x3F) << 8) | b0)
                h = 1 + (((b3 & 0x0F) << 10) | (b2 << 2) | ((b1 & 0xC0) >> 6))
                return w, h
    except (OSError, struct.error):
        return None, None
    return None, None


def _resolve_asset_path(source_path: str) -> Path:
    candidate = Path(source_path)
    if candidate.is_absolute():
        return candidate
    return (ROOT_DIR / candidate).resolve()


def _extract_with_system_ocr(file_path: Path) -> tuple[str, str, float]:
    """
    Runs real local OCR tooling when installed (Tesseract Arabic or Ghostscript txtwrite).
    If neither binary is installed on the host container, returns technical asset metadata
    and flags the job as manual-review without fabricating question/answer text.
    """
    ext = file_path.suffix.lower()
    tesseract_bin = shutil.which("tesseract")
    gs_bin = shutil.which("gs")

    if ext in SUPPORTED_IMAGE_EXTS and tesseract_bin:
        try:
            proc = subprocess.run(
                [tesseract_bin, str(file_path), "stdout", "-l", "ara+eng", "--psm", "6"],
                capture_output=True,
                text=True,
                timeout=30,
                check=False,
            )
            text = (proc.stdout or "").strip()
            if proc.returncode == 0 and text:
                return "tesseract-ara", text, 0.82
        except (OSError, subprocess.SubprocessError):
            pass

    if ext in SUPPORTED_DOC_EXTS and gs_bin:
        try:
            proc = subprocess.run(
                [gs_bin, "-q", "-dNODISPLAY", "-sDEVICE=txtwrite", "-o", "-", str(file_path)],
                capture_output=True,
                text=True,
                timeout=45,
                check=False,
            )
            text = (proc.stdout or "").strip()
            if proc.returncode == 0 and text:
                return "ghostscript-txt", text, 0.75
        except (OSError, subprocess.SubprocessError):
            pass

    size_bytes = file_path.stat().st_size if file_path.exists() else 0
    w, h = inspect_image_dimensions(file_path)
    dims_note = f"{w}x{h}" if w and h else "document"
    summary_ar = (
        f"مسودة تدقيق فني للملف ({file_path.name} — {dims_note} — {size_bytes} بايت). "
        "يتطلب استخلاصاً أو مراجعة تحريرية قبل الاعتماد."
    )
    return "manual-review", summary_ar, 0.0


def enqueue_ocr_job(
    conn: sqlite3.Connection,
    source_path: str,
    exam_id: int | None = None,
    textbook_id: int | None = None,
    requested_by_user_id: int | None = None,
    engine: str = "tesseract-ara",
) -> dict[str, Any]:
    resolved = _resolve_asset_path(source_path)
    sha256 = compute_file_sha256(resolved) if resolved.exists() and resolved.is_file() else None
    width, height = inspect_image_dimensions(resolved) if resolved.exists() else (None, None)
    now = utc_now()
    cursor = conn.execute(
        """
        INSERT INTO OcrJobs (
            exam_id, textbook_id, requested_by_user_id, source_path, sha256,
            width, height, engine, status, confidence, created_at, updated_at
        )
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'QUEUED', 0.0, ?, ?)
        """,
        (exam_id, textbook_id, requested_by_user_id, source_path, sha256, width, height, engine, now, now),
    )
    job_id = int(cursor.lastrowid)
    conn.commit()
    return fetch_ocr_job(conn, job_id)


def fetch_ocr_job(conn: sqlite3.Connection, job_id: int) -> dict[str, Any]:
    row = conn.execute("SELECT * FROM OcrJobs WHERE id = ?", (job_id,)).fetchone()
    if row is None:
        raise ValueError(f"OCR job {job_id} not found")
    return dict(row)


def run_ocr_on_job(conn: sqlite3.Connection, job_id: int) -> dict[str, Any]:
    job = fetch_ocr_job(conn, job_id)
    resolved = _resolve_asset_path(str(job["source_path"]))
    now = utc_now()

    if not resolved.exists() or not resolved.is_file():
        conn.execute(
            """
            UPDATE OcrJobs
            SET status = 'FAILED', error_message = ?, updated_at = ?
            WHERE id = ?
            """,
            (f"Source file not found: {job['source_path']}", now, job_id),
        )
        conn.commit()
        return fetch_ocr_job(conn, job_id)

    ext = resolved.suffix.lower()
    if ext not in SUPPORTED_IMAGE_EXTS and ext not in SUPPORTED_DOC_EXTS:
        conn.execute(
            """
            UPDATE OcrJobs
            SET status = 'FAILED', error_message = ?, updated_at = ?
            WHERE id = ?
            """,
            (f"Unsupported asset extension: {ext}", now, job_id),
        )
        conn.commit()
        return fetch_ocr_job(conn, job_id)

    conn.execute(
        "UPDATE OcrJobs SET status = 'PROCESSING', updated_at = ? WHERE id = ?",
        (now, job_id),
    )
    conn.commit()

    sha256 = compute_file_sha256(resolved)
    width, height = inspect_image_dimensions(resolved)
    engine_used, extracted_text, confidence = _extract_with_system_ocr(resolved)

    conn.execute(
        """
        UPDATE OcrJobs
        SET sha256 = ?, width = ?, height = ?, engine = ?, status = 'NEEDS_REVIEW',
            confidence = ?, extracted_text_ar = ?, error_message = NULL, updated_at = ?
        WHERE id = ?
        """,
        (sha256, width, height, engine_used, confidence, extracted_text, utc_now(), job_id),
    )
    conn.commit()
    return fetch_ocr_job(conn, job_id)


def process_pending_ocr_jobs(conn: sqlite3.Connection, limit: int = 20) -> list[dict[str, Any]]:
    rows = conn.execute(
        "SELECT id FROM OcrJobs WHERE status = 'QUEUED' ORDER BY id ASC LIMIT ?",
        (max(1, min(limit, 100)),),
    ).fetchall()
    return [run_ocr_on_job(conn, int(row["id"])) for row in rows]


def promote_ocr_job_to_question(
    conn: sqlite3.Connection,
    job_id: int,
    admin_id: int,
    admin_user_id: int,
    subject_code: str,
    grade_code: str,
    branch_code: str = "SCIENTIFIC",
    question_text_ar: str | None = None,
    question_type: str = "ESSAY",
    difficulty: str = "MEDIUM",
    source_code: str = "SRC-HALTAELAM-QUS",
) -> dict[str, Any]:
    """
    Promotes an OCR job into a NEEDS_REVIEW draft Question + ContentWorkflowItems entry.
    Strictly preserves anti-fabrication policy:
      - verification_level = 'NEEDS_REVIEW'
      - is_official_model_answer = 0
    """
    job = fetch_ocr_job(conn, job_id)
    text = (question_text_ar or job.get("extracted_text_ar") or "").strip()
    if not text:
        raise ValueError("Cannot promote empty OCR text without question_text_ar")

    grade_row = conn.execute("SELECT id, stage_id, code FROM Grades WHERE code = ?", (grade_code,)).fetchone()
    branch_row = conn.execute("SELECT id FROM Branches WHERE code = ?", (branch_code,)).fetchone()
    subject_row = conn.execute("SELECT id, code FROM Subjects WHERE code = ?", (subject_code,)).fetchone()
    src_row = conn.execute("SELECT id FROM Sources WHERE code = ?", (source_code,)).fetchone()
    if not src_row:
        src_row = conn.execute("SELECT id FROM Sources ORDER BY id ASC LIMIT 1").fetchone()
    if not grade_row or not branch_row or not subject_row or not src_row:
        raise ValueError("Valid grade_code, branch_code, subject_code, and source required")

    ext_ref = f"OCR-Q-{job_id}-{secrets.token_hex(3).upper()}"
    now = utc_now()
    q_cur = conn.execute(
        """
        INSERT INTO Questions (
            external_ref, stage_id, grade_id, branch_id, subject_id, exam_id,
            question_type, difficulty, question_text_ar, question_text_normalized,
            source_id, verification_level, is_test_data, updated_at
        )
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'NEEDS_REVIEW', 0, ?)
        """,
        (
            ext_ref,
            grade_row["stage_id"],
            grade_row["id"],
            branch_row["id"],
            subject_row["id"],
            job.get("exam_id"),
            question_type,
            difficulty,
            text,
            normalize_arabic(text),
            src_row["id"],
            now,
        ),
    )
    question_id = int(q_cur.lastrowid)

    conn.execute(
        """
        INSERT INTO Answers (
            question_id, answer_text_ar, explanation_ar, is_official_model_answer,
            source_id, verification_level
        )
        VALUES (?, ?, ?, 0, ?, 'NEEDS_REVIEW')
        """,
        (
            question_id,
            "مسودة غير معتمدة — بانتظار المراجعة التحريرية وإرفاق الجواب النموذجي الموثق.",
            f"منشأ عبر مسار OCR للمهمة #{job_id}",
            src_row["id"],
        ),
    )

    wf_cur = conn.execute(
        """
        INSERT INTO ContentWorkflowItems (
            entity_type, entity_id, title_ar, grade_code, subject_code,
            source_id, workflow_status, submitted_by_admin_id, updated_at
        )
        VALUES ('QUESTION', ?, ?, ?, ?, ?, 'NEEDS_REVIEW', ?, ?)
        """,
        (question_id, f"مسودة OCR #{job_id}: {text[:54]}", grade_row["code"], subject_row["code"], src_row["id"], admin_id, now),
    )
    conn.execute(
        """
        INSERT INTO ContentWorkflowHistory (
            workflow_item_id, actor_admin_id, from_status, to_status, notes_ar
        )
        VALUES (?, ?, NULL, 'NEEDS_REVIEW', 'تحويل مهمة OCR للمراجعة البشرية')
        """,
        (wf_cur.lastrowid, admin_id),
    )

    conn.execute(
        """
        UPDATE OcrJobs
        SET status = 'APPROVED', reviewed_by_admin_id = ?, created_question_id = ?, updated_at = ?
        WHERE id = ?
        """,
        (admin_user_id, question_id, now, job_id),
    )
    conn.commit()
    return {
        "job": fetch_ocr_job(conn, job_id),
        "question_id": question_id,
        "external_ref": ext_ref,
        "workflow_item_id": int(wf_cur.lastrowid),
        "verification_level": "NEEDS_REVIEW",
        "is_official_model_answer": False,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description="Iraqi Education OCR Pipeline CLI")
    parser.add_argument("--db", default=str(DEFAULT_DB_PATH), help="Path to SQLite database")
    parser.add_argument("--enqueue", default=None, help="Enqueue a relative or absolute scan path")
    parser.add_argument("--exam-id", type=int, default=None, help="Optional Exams.id")
    parser.add_argument("--run-batch", action="store_true", help="Process QUEUED OCR jobs")
    args = parser.parse_args()

    conn = sqlite3.connect(args.db)
    conn.row_factory = sqlite3.Row
    try:
        if args.enqueue:
            job = enqueue_ocr_job(conn, source_path=args.enqueue, exam_id=args.exam_id)
            print(f"Enqueued OCR job #{job['id']} (sha256={job['sha256']})")
        if args.run_batch:
            results = process_pending_ocr_jobs(conn)
            print(f"Processed {len(results)} OCR job(s)")
    finally:
        conn.close()


if __name__ == "__main__":
    main()
