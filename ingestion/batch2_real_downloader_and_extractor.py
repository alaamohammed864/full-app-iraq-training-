#!/usr/bin/env python3
"""
Batch 2 Real Iraqi Curriculum, Exam, Solutions & Mlazem Downloader + Extractor
- Fixes IRI non-ASCII URL percent-encoding and raises textbook size cap to 120MB.
- Downloads all remaining unique textbooks from textbooks_catalog.json across all 7 grades,
  reconciles duplicate_of rows in Textbooks, and extracts chapters via Ghostscript (gs).
- Expands exam papers & solution sheets covering missing years (2016-2025) across all 7 grades
  from qus.haltaelam.com, aselatna.com, and iraqedu.net (filtered strictly to post-content).
- Downloads verified sample mlazem PDFs from mlizm.haltaelam.com tagged NEEDS_REVIEW.
- Reconciles backend/db/iraqi_education.db truthfully (zero fabricated questions/answers).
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
import urllib.parse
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
    "User-Agent": "Mozilla/5.0 (X11; Linux x86_64) IraqiEduCollector/2.0",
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


def encode_iri(url: str) -> str:
    parts = urllib.parse.urlsplit(url.strip())
    # Preserve existing % escapes while safely encoding Arabic / spaces / brackets
    path = urllib.parse.quote(parts.path, safe="/%:@&=+$,;~!'()*")
    query = urllib.parse.quote(parts.query, safe="=&/%:+@,;~!'()*?")
    # Encode non-ASCII hostname if any
    netloc = parts.netloc
    try:
        netloc.encode("ascii")
    except UnicodeEncodeError:
        netloc = netloc.encode("idna").decode("ascii")
    return urllib.parse.urlunsplit((parts.scheme, netloc, path, query, ""))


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
            timeout=25,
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
            timeout=40,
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


def fetch_url_bytes(url: str, timeout: int = 30, max_bytes: int = 120 * 1024 * 1024) -> tuple[bytes | None, str | None]:
    if not url:
        return None, "Empty URL"
    safe_url = encode_iri(url)
    try:
        req = urllib.request.Request(safe_url, headers=HEADERS)
        with urllib.request.urlopen(req, timeout=timeout, context=SSL_CTX) as resp:
            status = getattr(resp, "status", 200)
            if status >= 400:
                return None, f"HTTP {status}"
            data = resp.read(max_bytes + 1)
            if len(data) > max_bytes:
                return None, f"Exceeded size cap ({max_bytes} bytes)"
            if "drive.google.com" in safe_url and (
                data.lstrip().startswith(b"<")
                or (b"confirm=" in data[:8192] and b"<!DOCTYPE html" in data[:300])
            ):
                html = data.decode("utf-8", errors="ignore")
                m_uuid = re.search(r'name="uuid"\s+value="([^"]+)"', html)
                m_conf = re.search(r'name="confirm"\s+value="([^"]+)"', html) or re.search(r'confirm=([0-9A-Za-z_-]+)', html)
                m_id = re.search(r'[?&]id=([0-9A-Za-z_-]+)', safe_url)
                if m_conf and m_id:
                    qs = f"https://drive.usercontent.google.com/download?id={m_id.group(1)}&export=download&confirm={m_conf.group(1)}"
                    if m_uuid:
                        qs += f"&uuid={m_uuid.group(1)}"
                    req2 = urllib.request.Request(qs, headers=HEADERS)
                    with urllib.request.urlopen(req2, timeout=timeout, context=SSL_CTX) as resp2:
                        data = resp2.read(max_bytes + 1)
                    if len(data) > max_bytes:
                        return None, f"Exceeded size cap ({max_bytes} bytes)"
            return data, None
    except urllib.error.HTTPError as e:
        return None, f"HTTP {e.code}: {e.reason}"
    except Exception as e:
        return None, f"{type(e).__name__}: {e}"


def extract_iraqedu_article_images(html: str) -> list[str]:
    idx = html.find("post-content")
    if idx == -1:
        idx = html.find("entry-content")
    if idx == -1:
        return []
    chunk = html[idx : idx + 35000]
    for stop in ["yarpp", "related-posts", "sharedaddy", "comments", "<footer", "sidebar", "post-share", "post-tags", "author-box"]:
        sp = chunk.lower().find(stop)
        if sp != -1 and sp > 200:
            chunk = chunk[:sp]
    imgs = re.findall(r"https://iraqedu\.net/wp-content/uploads/[^\s\"'<>]+\.(?:jpg|jpeg|png|webp|pdf)", chunk, re.I)
    orig = [i for i in dict.fromkeys(imgs) if not re.search(r"-\d+x\d+\.(?:jpg|jpeg|png|webp)$", i, re.I)]
    return orig


def drive_view_to_download(url: str) -> str:
    m = re.search(r"/file/d/([0-9A-Za-z_-]+)", url) or re.search(r"[?&]id=([0-9A-Za-z_-]+)", url)
    if m:
        return f"https://drive.google.com/uc?export=download&id={m.group(1)}"
    return url


def run_batch2() -> dict[str, Any]:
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
        iqe_all = json.load(f)
    with open(ROOT / "data" / "catalog" / "mlizm_summaries_catalog.json", "r", encoding="utf-8") as f:
        mlizm_catalog = json.load(f)["items"]

    failures: list[dict[str, Any]] = []
    seen_sha256: dict[str, str] = {}
    for p in ARCHIVE_DIR.rglob("*"):
        if p.is_file():
            seen_sha256[sha256_bytes(p.read_bytes())] = str(p.relative_to(ROOT))

    conn = sqlite3.connect(str(ROOT / REAL_DB_PATH))
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys = ON;")

    # ------------------------------------------------------------------
    # 1. ALL REMAINING UNIQUE TEXTBOOKS (72 remaining out of 92 unique URLs)
    # ------------------------------------------------------------------
    existing_tb_refs = {
        r["external_ref"]: r["local_path"]
        for r in conn.execute("SELECT external_ref, local_path FROM Textbooks WHERE local_path IS NOT NULL AND local_path != ''").fetchall()
        if (ROOT / r["local_path"]).exists()
    }
    remaining_tbs = [
        item for item in tb_catalog
        if not item.get("duplicate_of") and item.get("download_url") and item["id"] not in existing_tb_refs
    ]

    def _download_tb(item: dict) -> dict[str, Any]:
        gcode = item["grade_code"]
        stage = STAGE_FOR_GRADE[gcode]
        scode = detect_subject_code((item.get("subject_label") or "") + " " + (item.get("book_title_ar") or ""))
        yr = str(item.get("edition_year") or 2026)
        url = item["download_url"]
        dest_dir = ARCHIVE_DIR / stage / gcode / scode / yr / "TEXTBOOK"
        dest_dir.mkdir(parents=True, exist_ok=True)
        dest = dest_dir / f"{item['id']}.pdf"

        if dest.exists() and dest.stat().st_size > 1024:
            data = dest.read_bytes()
            if detect_binary_kind(data) == "pdf":
                return {"ok": True, "item": item, "path": dest, "data": data, "scode": scode, "stage": stage, "year": yr, "already": True}

        data, err = fetch_url_bytes(url, timeout=45, max_bytes=120 * 1024 * 1024)
        if err or not data:
            return {"ok": False, "source": "textbooks_catalog", "id": item["id"], "url": url, "reason": err or "Empty payload"}
        kind = detect_binary_kind(data)
        if kind != "pdf":
            return {"ok": False, "source": "textbooks_catalog", "id": item["id"], "url": url, "reason": f"Non-PDF response (detected={kind or 'html/unknown'})"}
        dest.write_bytes(data)
        return {"ok": True, "item": item, "path": dest, "data": data, "scode": scode, "stage": stage, "year": yr, "already": False}

    print(f"[Batch 2] Downloading {len(remaining_tbs)} remaining unique textbooks...")
    downloaded_textbooks: list[dict[str, Any]] = []
    with ThreadPoolExecutor(max_workers=8) as pool:
        futs = [pool.submit(_download_tb, it) for it in remaining_tbs]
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
                "local_path": rel_path,
                "size_bytes": len(data),
                "sha256": digest,
                "duplicate_of": dup_of,
                "page_count": page_count,
                "extracted_sample": "\n".join(toc_lines[:20])[:1200],
                "detected_chapters": chapters,
            })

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

    # Reconcile duplicate_of rows in textbooks_catalog so shared-edition branches link to the verified PDF
    reconciled_shared_tbs = 0
    for item in tb_catalog:
        dup_ref = item.get("duplicate_of")
        if not dup_ref:
            continue
        src_row = conn.execute(
            "SELECT local_path, file_size_bytes, sha256, page_count FROM Textbooks WHERE external_ref = ?",
            (dup_ref,),
        ).fetchone()
        if src_row and src_row["local_path"] and (ROOT / src_row["local_path"]).exists():
            dst_row = conn.execute("SELECT id, local_path FROM Textbooks WHERE external_ref = ?", (item["id"],)).fetchone()
            if dst_row and (not dst_row["local_path"] or not (ROOT / dst_row["local_path"]).exists()):
                conn.execute(
                    """
                    UPDATE Textbooks
                    SET local_path = ?, file_size_bytes = ?, sha256 = ?, page_count = ?, verification_level = 'SOURCE_ATTACHED'
                    WHERE id = ?
                    """,
                    (src_row["local_path"], src_row["file_size_bytes"], src_row["sha256"], src_row["page_count"], dst_row["id"]),
                )
                reconciled_shared_tbs += 1

    conn.commit()

    # ------------------------------------------------------------------
    # 2. BATCH 2 EXAM PAPERS (FILLING MISSING YEARS 2016-2025 & SUBJECTS)
    # ------------------------------------------------------------------
    already_downloaded_refs = {
        Path(r["source_path"]).stem.rsplit("_p", 1)[0]
        for r in conn.execute("SELECT source_path FROM OcrJobs").fetchall()
    }
    # Map sanitized external_ref -> already archived
    existing_exam_ids_in_ocr = {
        r["external_ref"]
        for r in conn.execute("SELECT e.external_ref FROM OcrJobs o JOIN Exams e ON o.exam_id = e.id").fetchall()
    }

    exam_jobs_meta: list[dict[str, Any]] = []
    seen_meta_refs: set[str] = set()

    # 2A. QUS Exams: prioritize missing years & diverse subjects per grade (up to 6 per grade = 42 papers)
    qus_grade_counts: dict[str, int] = {}
    qus_grade_year_seen: set[tuple[str, str, str]] = set()
    for item in qus_catalog:
        ref = "QUS-" + item["slug"]
        if ref in existing_exam_ids_in_ocr or ref in seen_meta_refs:
            continue
        gcode, _ = detect_grade_branch((item.get("grade_ar") or "") + " " + (item.get("title_ar") or "") + " " + item.get("slug", ""))
        if gcode not in STAGE_FOR_GRADE:
            continue
        urls = (item.get("image_urls") or [])[:4]
        if not urls:
            continue
        yr = str(item.get("year") or "UNKNOWN")
        scode = detect_subject_code((item.get("subject_ar") or "") + " " + (item.get("title_ar") or ""))
        if qus_grade_counts.get(gcode, 0) >= 6:
            continue
        if (gcode, yr, scode) in qus_grade_year_seen and qus_grade_counts.get(gcode, 0) >= 3:
            continue
        qus_grade_counts[gcode] = qus_grade_counts.get(gcode, 0) + 1
        qus_grade_year_seen.add((gcode, yr, scode))
        seen_meta_refs.add(ref)
        rcode = detect_round_code((item.get("round_ar") or "") + " " + item.get("slug", ""))
        exam_jobs_meta.append({
            "external_ref": ref,
            "stage_code": STAGE_FOR_GRADE[gcode],
            "grade_code": gcode,
            "subject_code": scode,
            "year": yr,
            "round_code": rcode,
            "title_ar": item.get("title_ar"),
            "source_name": item.get("source_name"),
            "source_page_url": item.get("url"),
            "urls": urls,
        })

    # 2B. Aselatna Ministerial (2017-2025 across G06_PRI, G03_INT, G06_PRE — up to 24 papers)
    ase_grade_year_seen: set[tuple[str, str, str]] = set()
    ase_added = 0
    for item in ase_catalog:
        if ase_added >= 24:
            break
        ref = "ASE-" + str(item["id"])
        if ref in existing_exam_ids_in_ocr or ref in seen_meta_refs:
            continue
        yr = item.get("year")
        if not yr or yr < 2017 or yr > 2025:
            continue
        txt = (item.get("title_ar") or "") + " " + " ".join(item.get("labels", []))
        gcode, _ = detect_grade_branch(txt)
        if gcode not in STAGE_FOR_GRADE:
            continue
        scode = detect_subject_code(txt)
        if (gcode, str(yr), scode) in ase_grade_year_seen:
            continue
        urls = (item.get("image_urls") or [])[:4]
        if not urls:
            continue
        ase_grade_year_seen.add((gcode, str(yr), scode))
        seen_meta_refs.add(ref)
        ase_added += 1
        rcode = detect_round_code(txt)
        exam_jobs_meta.append({
            "external_ref": ref,
            "stage_code": STAGE_FOR_GRADE[gcode],
            "grade_code": gcode,
            "subject_code": scode,
            "year": str(yr),
            "round_code": rcode,
            "title_ar": item.get("title_ar"),
            "source_name": item.get("source_name"),
            "source_page_url": item.get("source_url"),
            "urls": urls,
        })

    # 2C. IraqEdu Ministerial 2016/2024/2025 + Chapter Solutions + Intensive Reviews
    iqe_candidates: list[tuple[str, dict]] = []
    # Prioritize 2016, 2024, 2025 ministerial posts
    yr_counts: dict[int, int] = {}
    for item in iqe_all.get("ministerial_with_solutions", []):
        yr = item.get("year")
        if yr in {2016, 2017, 2018, 2019, 2020, 2024, 2025} and yr_counts.get(yr, 0) < 3:
            if item["id"] not in existing_exam_ids_in_ocr:
                yr_counts[yr] = yr_counts.get(yr, 0) + 1
                iqe_candidates.append(("MINISTERIAL", item))
    for item in iqe_all.get("chapter_solutions", [])[:5]:
        iqe_candidates.append(("CHAPTER_SOLUTION", item))
    for item in iqe_all.get("intensive_reviews", [])[:5]:
        iqe_candidates.append(("INTENSIVE_REVIEW", item))

    def _scrape_iqe(kind_item: tuple[str, dict]) -> dict[str, Any]:
        kind_tag, item = kind_item
        url = item.get("source_url") or ""
        raw, err = fetch_url_bytes(url, timeout=15, max_bytes=2 * 1024 * 1024)
        if err or not raw:
            return {"ok": False, "source": "iraqedu.net", "id": item["id"], "url": url, "reason": err or "empty"}
        html = raw.decode("utf-8", errors="ignore")
        orig = extract_iraqedu_article_images(html)
        if not orig:
            has_tg = "t.me/" in html
            return {
                "ok": False,
                "source": "iraqedu.net",
                "id": item["id"],
                "url": url,
                "reason": "Direct files gated behind Telegram bot (no direct article media)" if has_tg else "No article exam media found",
            }
        gcode, _ = detect_grade_branch(item.get("title_ar") or "")
        gcode = gcode or "G06_PRE"
        scode = detect_subject_code(item.get("title_ar") or "")
        rcode = "SOLUTIONS_REVIEWS" if kind_tag in {"CHAPTER_SOLUTION", "INTENSIVE_REVIEW"} else detect_round_code(item.get("title_ar") or "")
        yr = str(item.get("year") or 2025)
        return {
            "ok": True,
            "meta": {
                "external_ref": item["id"],
                "stage_code": STAGE_FOR_GRADE.get(gcode, "PREPARATORY"),
                "grade_code": gcode,
                "subject_code": scode,
                "year": yr,
                "round_code": rcode,
                "title_ar": item.get("title_ar"),
                "source_name": item.get("source_name") or "المساعد التعليمي (iraqedu.net)",
                "source_page_url": url,
                "urls": orig[:4],
                "kind_tag": kind_tag,
            },
        }

    print(f"[Batch 2] Scraping {len(iqe_candidates)} IraqEdu ministerial/solution/review posts...")
    with ThreadPoolExecutor(max_workers=6) as pool:
        for fut in as_completed([pool.submit(_scrape_iqe, c) for c in iqe_candidates]):
            res = fut.result()
            if not res["ok"]:
                failures.append({k: v for k, v in res.items() if k != "ok"})
            else:
                meta = res["meta"]
                if meta["external_ref"] not in seen_meta_refs:
                    seen_meta_refs.add(meta["external_ref"])
                    exam_jobs_meta.append(meta)

    page_download_tasks: list[tuple[dict, int, str]] = []
    for meta in exam_jobs_meta:
        for idx, u in enumerate(meta["urls"], start=1):
            page_download_tasks.append((meta, idx, u))

    def _download_exam_asset(task: tuple[dict, int, str]) -> dict[str, Any]:
        meta, idx, u = task
        dest_dir = ARCHIVE_DIR / meta["stage_code"] / meta["grade_code"] / meta["subject_code"] / meta["year"] / meta["round_code"]
        dest_dir.mkdir(parents=True, exist_ok=True)
        safe_id = re.sub(r"[^A-Za-z0-9_-]", "_", meta["external_ref"])
        data, err = fetch_url_bytes(u, timeout=20, max_bytes=20 * 1024 * 1024)
        if err or not data:
            return {"ok": False, "source": meta["source_name"], "id": meta["external_ref"], "url": u, "reason": err or "Empty payload"}
        kind = detect_binary_kind(data)
        if not kind:
            return {"ok": False, "source": meta["source_name"], "id": meta["external_ref"], "url": u, "reason": "Unsupported/HTML content"}
        dest = dest_dir / f"{safe_id}_p{idx}.{kind}"
        dest.write_bytes(data)
        return {"ok": True, "meta": meta, "page_idx": idx, "url": u, "path": dest, "data": data, "kind": kind}

    print(f"[Batch 2] Downloading {len(page_download_tasks)} exam/solution pages across {len(exam_jobs_meta)} papers...")
    downloaded_exam_files: list[dict[str, Any]] = []
    with ThreadPoolExecutor(max_workers=10) as pool:
        for fut in as_completed([pool.submit(_download_exam_asset, t) for t in page_download_tasks]):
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
                "kind_tag": meta.get("kind_tag", "EXAM"),
            })

    # Ensure Exams rows exist for chapter solutions / intensive reviews, then enqueue OcrJobs
    stage_ids = dict(conn.execute("SELECT code, id FROM EducationalStages").fetchall())
    grade_ids = dict(conn.execute("SELECT code, id FROM Grades").fetchall())
    branch_ids = dict(conn.execute("SELECT code, id FROM Branches").fetchall())
    subject_ids = dict(conn.execute("SELECT code, id FROM Subjects").fetchall())
    round_ids = dict(conn.execute("SELECT code, id FROM ExamRounds").fetchall())
    src_iqe_rev = conn.execute("SELECT id FROM Sources WHERE code = 'SRC-IRAQEDU-REVIEWS'").fetchone()
    src_iqe_min = conn.execute("SELECT id FROM Sources WHERE code = 'SRC-IRAQEDU'").fetchone()

    ocr_enqueued = 0
    for ef in downloaded_exam_files:
        if ef["duplicate_of"]:
            continue
        existing_job = conn.execute("SELECT id FROM OcrJobs WHERE source_path = ?", (ef["local_path"],)).fetchone()
        if existing_job:
            continue
        ex_row = conn.execute("SELECT id FROM Exams WHERE external_ref = ?", (ef["external_ref"],)).fetchone()
        exam_id = ex_row["id"] if ex_row else None
        if exam_id is None and ef["external_ref"].startswith("IQE-"):
            cat = "REVIEW_CANDIDATE" if ef["kind_tag"] in {"CHAPTER_SOLUTION", "INTENSIVE_REVIEW"} else "MINISTERIAL"
            ver = "NEEDS_REVIEW" if cat == "REVIEW_CANDIDATE" else "SOURCE_ATTACHED"
            src_id = (src_iqe_rev["id"] if cat == "REVIEW_CANDIDATE" and src_iqe_rev else src_iqe_min["id"])
            yr_int = int(ef["year"]) if str(ef["year"]).isdigit() else None
            cur = conn.execute(
                """
                INSERT OR IGNORE INTO Exams(
                    external_ref, stage_id, grade_id, branch_id, subject_id, exam_year, round_id,
                    exam_category, title_ar, paper_url, source_id, verification_level, is_free_preview
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)
                """,
                (
                    ef["external_ref"],
                    stage_ids.get(ef["stage_code"], 3),
                    grade_ids.get(ef["grade_code"], 12),
                    branch_ids.get("GENERAL", 1),
                    subject_ids.get(ef["subject_code"], subject_ids.get("OTHER")),
                    yr_int,
                    round_ids.get(ef["round_code"], round_ids.get("GENERAL")),
                    cat,
                    ef["title_ar"] or ef["external_ref"],
                    ef["source_page_url"],
                    src_id,
                    ver,
                ),
            )
            ex2 = conn.execute("SELECT id FROM Exams WHERE external_ref = ?", (ef["external_ref"],)).fetchone()
            exam_id = ex2["id"] if ex2 else cur.lastrowid

        job = enqueue_ocr_job(conn, source_path=ef["local_path"], exam_id=exam_id, engine="tesseract-ara")
        run_ocr_on_job(conn, int(job["id"]))
        ocr_enqueued += 1

    conn.commit()

    # ------------------------------------------------------------------
    # 3. MLAZEM / TEACHER SUMMARIES SAMPLE (1 per grade across 7 grades)
    # ------------------------------------------------------------------
    mlazem_selected: list[dict] = []
    mlazem_seen_grades: set[str] = set()
    for item in mlizm_catalog:
        gc = item.get("grade_code")
        lbl = item.get("subject_label") or ""
        if gc in STAGE_FOR_GRADE and gc not in mlazem_seen_grades and "ملزمة" in lbl:
            mlazem_seen_grades.add(gc)
            mlazem_selected.append(item)

    mlazem_downloaded: list[dict[str, Any]] = []
    for item in mlazem_selected:
        page_url = item["source_url"]
        raw, err = fetch_url_bytes(page_url, timeout=15, max_bytes=1 * 1024 * 1024)
        if err or not raw:
            failures.append({"source": item["source_name"], "id": page_url, "url": page_url, "reason": err or "empty"})
            continue
        html = raw.decode("utf-8", errors="ignore")
        drives = list(dict.fromkeys(re.findall(r"https?://drive\.google\.com/[^\s\"'<>]+", html, re.I)))
        if not drives:
            failures.append({"source": item["source_name"], "id": page_url, "url": page_url, "reason": "No Google Drive PDF link found on summary page"})
            continue
        dl_url = drive_view_to_download(drives[0])
        pdf_bytes, dl_err = fetch_url_bytes(dl_url, timeout=30, max_bytes=60 * 1024 * 1024)
        if dl_err or not pdf_bytes or detect_binary_kind(pdf_bytes) != "pdf":
            failures.append({"source": item["source_name"], "id": drives[0], "url": dl_url, "reason": dl_err or "Non-PDF Drive response"})
            continue
        gcode = item["grade_code"]
        stage = STAGE_FOR_GRADE[gcode]
        scode = detect_subject_code(item.get("subject_label") or "")
        dest_dir = ARCHIVE_DIR / stage / gcode / scode / "2026" / "MLAZEM_SUMMARY"
        dest_dir.mkdir(parents=True, exist_ok=True)
        slug_host = urllib.parse.urlsplit(page_url).netloc.split(".")[0]
        dest = dest_dir / f"MLZ-{gcode}-{slug_host}.pdf"
        dest.write_bytes(pdf_bytes)
        digest = sha256_bytes(pdf_bytes)
        page_count = count_pdf_pages_gs(dest)
        sample_lines = extract_pdf_text_gs(dest, 1, 5)
        mlazem_downloaded.append({
            "grade_code": gcode,
            "subject_code": scode,
            "subject_label": item.get("subject_label"),
            "source_name": item.get("source_name"),
            "source_page_url": page_url,
            "download_url": dl_url,
            "local_path": str(dest.relative_to(ROOT)),
            "size_bytes": len(pdf_bytes),
            "sha256": digest,
            "page_count": page_count,
            "classification": "مصدر غير رسمي يحتاج مراجعة",
            "selectable_text_lines_p1_5": len(sample_lines),
        })

    # Re-read verified counts from DB & disk
    archive_files = [p for p in ARCHIVE_DIR.rglob("*") if p.is_file()]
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

    with open(ROOT / "data" / "processed" / "batch2_textbook_extractions.json", "w", encoding="utf-8") as f:
        json.dump({"generated_at": datetime.now(timezone.utc).isoformat(), "items": downloaded_textbooks}, f, ensure_ascii=False, indent=2)
    with open(ROOT / "data" / "processed" / "batch2_exam_downloads_manifest.json", "w", encoding="utf-8") as f:
        json.dump({"generated_at": datetime.now(timezone.utc).isoformat(), "items": downloaded_exam_files}, f, ensure_ascii=False, indent=2)
    with open(ROOT / "data" / "processed" / "batch2_mlazem_extractions.json", "w", encoding="utf-8") as f:
        json.dump({"generated_at": datetime.now(timezone.utc).isoformat(), "items": mlazem_downloaded}, f, ensure_ascii=False, indent=2)
    with open(ROOT / "data" / "reports" / "batch2_download_failures.json", "w", encoding="utf-8") as f:
        json.dump({"generated_at": datetime.now(timezone.utc).isoformat(), "total_failures": len(failures), "items": failures}, f, ensure_ascii=False, indent=2)

    report = {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "batch": "BATCH_2",
        "batch2_attempted": {
            "remaining_unique_textbooks": len(remaining_tbs),
            "exam_and_solution_papers": len(exam_jobs_meta),
            "exam_page_urls": len(page_download_tasks),
            "mlazem_pages": len(mlazem_selected),
        },
        "batch2_results": {
            "textbooks_downloaded_this_batch": len(downloaded_textbooks),
            "textbooks_shared_reconciled": reconciled_shared_tbs,
            "chapters_inserted_this_batch": chapters_inserted,
            "exam_papers_downloaded_this_batch": len({x["external_ref"] for x in downloaded_exam_files}),
            "exam_pages_downloaded_this_batch": len(downloaded_exam_files),
            "mlazem_pdfs_downloaded_this_batch": len(mlazem_downloaded),
            "ocr_jobs_added_this_batch": ocr_enqueued,
            "failures_logged": len(failures),
        },
        "cumulative_archive_on_disk": {
            "total_files_in_data_archive": len(archive_files),
            "total_pdfs_in_data_archive": sum(1 for p in archive_files if p.suffix.lower() == ".pdf"),
            "total_images_in_data_archive": sum(1 for p in archive_files if p.suffix.lower() in {".jpg", ".jpeg", ".png", ".webp"}),
        },
        "database_verified_counts": db_counts,
    }
    with open(ROOT / "data" / "reports" / "batch2_verification_report.json", "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=2)
    return report


if __name__ == "__main__":
    res = run_batch2()
    print(json.dumps(res, ensure_ascii=False, indent=2))
