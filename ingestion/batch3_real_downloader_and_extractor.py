#!/usr/bin/env python3
"""
Batch 3 Real Iraqi Curriculum, Exam, Solutions & Mlazem Downloader + Extractor
- Targets all remaining missing (grade, year) combinations across 2016-2025 for all 7 active grades.
- Attempts TB-G03_INT-GENERAL-06 with 250MB cap and logs any unreachable textbook URLs honestly.
- Downloads additional chapter solutions, intensive reviews, and mlazem PDFs across subjects.
- Saves clean NFKC-normalized PDF text extracts (pages 1-15) into data/processed/textbooks_text/.
- Reconciles backend/db/iraqi_education.db truthfully (zero fabricated OCR questions/answers).
"""
from __future__ import annotations

import json
import os
import re
import sqlite3
import subprocess
import sys
import unicodedata
import urllib.parse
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
from ingestion.batch2_real_downloader_and_extractor import (
    ARCHIVE_DIR,
    ROOT,
    STAGE_FOR_GRADE,
    count_pdf_pages_gs,
    detect_binary_kind,
    drive_view_to_download,
    extract_iraqedu_article_images,
    fetch_url_bytes,
    reverse_visual_rtl_line,
    sha256_bytes,
)


def extract_clean_pdf_text_nfkc(pdf_path: Path, first_page: int = 1, last_page: int = 15) -> list[str]:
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
            timeout=45,
        )
        cleaned: list[str] = []
        for raw_line in (proc.stdout or "").splitlines():
            if raw_line.strip().startswith("****") or "Output may be incorrect" in raw_line:
                continue
            norm = unicodedata.normalize("NFKC", reverse_visual_rtl_line(raw_line))
            norm = re.sub(r"\s+", " ", norm).strip()
            if len(norm) >= 3:
                cleaned.append(norm)
        return cleaned
    except Exception:
        return []


def run_batch3() -> dict[str, Any]:
    os.makedirs(ARCHIVE_DIR, exist_ok=True)
    txt_out_dir = ROOT / "data" / "processed" / "textbooks_text"
    txt_out_dir.mkdir(parents=True, exist_ok=True)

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
    # 1. REMAINING 2 TEXTBOOKS (TB-G03_INT-GENERAL-06 @ 250MB + TB-G06_PRE-SCIENTIFIC-04)
    # ------------------------------------------------------------------
    tb_downloaded_count = 0
    chapters_inserted = 0
    missing_tbs = conn.execute(
        "SELECT id, external_ref, title_ar, pdf_url FROM Textbooks WHERE local_path IS NULL OR local_path = ''"
    ).fetchall()

    for tb_row in missing_tbs:
        ref = tb_row["external_ref"]
        url = tb_row["pdf_url"] or ""
        cat_item = next((x for x in tb_catalog if x["id"] == ref), None)
        gcode = (cat_item or {}).get("grade_code") or "G03_INT"
        stage = STAGE_FOR_GRADE.get(gcode, "INTERMEDIATE")
        scode = detect_subject_code(((cat_item or {}).get("subject_label") or "") + " " + (tb_row["title_ar"] or ""))
        yr = str((cat_item or {}).get("edition_year") or 2026)

        if "drive.google.com" not in url and not url.lower().endswith(".pdf"):
            raw, err = fetch_url_bytes(url, timeout=12, max_bytes=1 * 1024 * 1024)
            if err or not raw:
                failures.append({"source": "textbooks_catalog", "id": ref, "url": url, "reason": err or "Unreachable page"})
                continue
            html = raw.decode("utf-8", errors="ignore")
            drives = re.findall(r"https?://drive\.google\.com/[^\s\"'<>]+", html, re.I)
            if not drives:
                failures.append({"source": "textbooks_catalog", "id": ref, "url": url, "reason": "No PDF/Drive download link on textbook page"})
                continue
            url = drive_view_to_download(drives[0])

        print(f"[Batch 3] Attempting large/remaining textbook {ref}...")
        data, err = fetch_url_bytes(url, timeout=90, max_bytes=250 * 1024 * 1024)
        if err or not data or detect_binary_kind(data) != "pdf":
            failures.append({"source": "textbooks_catalog", "id": ref, "url": url, "reason": err or "Non-PDF response"})
            continue

        dest_dir = ARCHIVE_DIR / stage / gcode / scode / yr / "TEXTBOOK"
        dest_dir.mkdir(parents=True, exist_ok=True)
        dest = dest_dir / f"{ref}.pdf"
        dest.write_bytes(data)
        rel_path = str(dest.relative_to(ROOT))
        digest = sha256_bytes(data)
        pages = count_pdf_pages_gs(dest)
        conn.execute(
            """
            UPDATE Textbooks
            SET local_path = ?, file_size_bytes = ?, sha256 = ?, page_count = ?, verification_level = 'SOURCE_ATTACHED'
            WHERE id = ?
            """,
            (rel_path, len(data), digest, pages, tb_row["id"]),
        )
        tb_downloaded_count += 1
        toc_lines = extract_clean_pdf_text_nfkc(dest, 1, 15)
        chapters = [l for l in toc_lines if any(k in l for k in ["الفصل", "الوحدة", "الباب", "المحتويات", "الفهرس", "الدرس"])][:12]
        if chapters and conn.execute("SELECT COUNT(*) FROM TextbookChapters WHERE textbook_id = ?", (tb_row["id"],)).fetchone()[0] == 0:
            for idx, ch in enumerate(chapters, start=1):
                conn.execute("INSERT INTO TextbookChapters(textbook_id, chapter_number, title_ar) VALUES (?, ?, ?)", (tb_row["id"], idx, ch[:180]))
                chapters_inserted += 1

    conn.commit()

    # Export clean NFKC text extracts (pages 1..15) for all downloaded unique textbook PDFs
    all_tb_rows = conn.execute(
        "SELECT DISTINCT external_ref, local_path FROM Textbooks WHERE local_path IS NOT NULL AND local_path != ''"
    ).fetchall()
    extracted_txt_files = 0
    seen_pdf_paths: set[str] = set()
    for r in all_tb_rows:
        lp = r["local_path"]
        if lp in seen_pdf_paths:
            continue
        seen_pdf_paths.add(lp)
        pdf_p = ROOT / lp
        if not pdf_p.exists():
            continue
        out_txt = txt_out_dir / f"{pdf_p.stem}.txt"
        if not out_txt.exists():
            lines = extract_clean_pdf_text_nfkc(pdf_p, 1, 15)
            if lines:
                out_txt.write_text("\n".join(lines), encoding="utf-8")
                extracted_txt_files += 1
        else:
            extracted_txt_files += 1

    # ------------------------------------------------------------------
    # 2. TARGETED FILL OF MISSING (GRADE, YEAR) & SUBJECTS ACROSS 2016-2025
    # ------------------------------------------------------------------
    existing_exam_ids_in_ocr = {
        r["external_ref"]
        for r in conn.execute("SELECT e.external_ref FROM OcrJobs o JOIN Exams e ON o.exam_id = e.id").fetchall()
    }
    # Current (grade, year) already downloaded
    have_grade_year: set[tuple[str, int]] = set()
    for r in conn.execute(
        "SELECT DISTINCT g.code, e.exam_year FROM OcrJobs o JOIN Exams e ON o.exam_id = e.id JOIN Grades g ON e.grade_id = g.id WHERE e.exam_year IS NOT NULL"
    ).fetchall():
        have_grade_year.add((r[0], int(r[1])))

    exam_jobs_meta: list[dict[str, Any]] = []
    seen_meta_refs: set[str] = set()
    target_grade_year_added: dict[tuple[str, int], int] = {}

    def _want_grade_year(gcode: str, yr: int, max_per_missing_gy: int = 2) -> bool:
        if (gcode, yr) not in have_grade_year:
            return target_grade_year_added.get((gcode, yr), 0) < max_per_missing_gy
        return False

    # 2A. Aselatna missing grade-years (especially G06_PRI 2018-2025, G03_INT 2021-2025)
    for item in ase_catalog:
        ref = "ASE-" + str(item["id"])
        if ref in existing_exam_ids_in_ocr or ref in seen_meta_refs:
            continue
        yr = item.get("year")
        if not yr or yr < 2016 or yr > 2025:
            continue
        txt = (item.get("title_ar") or "") + " " + " ".join(item.get("labels", []))
        gcode, _ = detect_grade_branch(txt)
        if gcode not in STAGE_FOR_GRADE:
            continue
        urls = (item.get("image_urls") or [])[:4]
        if not urls:
            continue
        if _want_grade_year(gcode, int(yr), max_per_missing_gy=2):
            target_grade_year_added[(gcode, int(yr))] = target_grade_year_added.get((gcode, int(yr)), 0) + 1
            seen_meta_refs.add(ref)
            scode = detect_subject_code(txt)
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
                "kind_tag": "EXAM",
            })

    # 2B. QUS missing grade-years (especially G06_PRI 2021-2025, G01_INT 2020-2025, G02_INT 2020/2022, G04_PRE 2023/2025, G05_PRE 2023-2025)
    for item in qus_catalog:
        ref = "QUS-" + item["slug"]
        if ref in existing_exam_ids_in_ocr or ref in seen_meta_refs:
            continue
        yr = item.get("year")
        if not yr or yr < 2016 or yr > 2025:
            continue
        gcode, _ = detect_grade_branch((item.get("grade_ar") or "") + " " + (item.get("title_ar") or "") + " " + item.get("slug", ""))
        if gcode not in STAGE_FOR_GRADE:
            continue
        urls = (item.get("image_urls") or [])[:4]
        if not urls:
            continue
        if _want_grade_year(gcode, int(yr), max_per_missing_gy=2):
            target_grade_year_added[(gcode, int(yr))] = target_grade_year_added.get((gcode, int(yr)), 0) + 1
            seen_meta_refs.add(ref)
            scode = detect_subject_code((item.get("subject_ar") or "") + " " + (item.get("title_ar") or ""))
            rcode = detect_round_code((item.get("round_ar") or "") + " " + item.get("slug", ""))
            exam_jobs_meta.append({
                "external_ref": ref,
                "stage_code": STAGE_FOR_GRADE[gcode],
                "grade_code": gcode,
                "subject_code": scode,
                "year": str(yr),
                "round_code": rcode,
                "title_ar": item.get("title_ar"),
                "source_name": item.get("source_name"),
                "source_page_url": item.get("url"),
                "urls": urls,
                "kind_tag": "EXAM",
            })

    # Also add missing G06_PRE subjects (ECONOMICS, GEOGRAPHY, HISTORY, FRENCH, PHYSICS, CHEMISTRY, BIOLOGY)
    g06_pre_subjs_added: dict[str, int] = {}
    for item in ase_catalog + qus_catalog:
        is_ase = "labels" in item
        ref = ("ASE-" + str(item["id"])) if is_ase else ("QUS-" + item["slug"])
        if ref in existing_exam_ids_in_ocr or ref in seen_meta_refs:
            continue
        yr = item.get("year")
        if not yr or yr < 2017 or yr > 2025:
            continue
        txt = ((item.get("title_ar") or "") + " " + " ".join(item.get("labels", []))) if is_ase else ((item.get("grade_ar") or "") + " " + (item.get("title_ar") or "") + " " + item.get("slug", ""))
        gcode, _ = detect_grade_branch(txt)
        if gcode != "G06_PRE":
            continue
        scode = detect_subject_code(txt)
        if scode not in {"ECONOMICS", "GEOGRAPHY", "HISTORY", "FRENCH", "PHYSICS", "CHEMISTRY", "BIOLOGY"}:
            continue
        if g06_pre_subjs_added.get(scode, 0) >= 2:
            continue
        urls = (item.get("image_urls") or [])[:4]
        if not urls:
            continue
        g06_pre_subjs_added[scode] = g06_pre_subjs_added.get(scode, 0) + 1
        seen_meta_refs.add(ref)
        exam_jobs_meta.append({
            "external_ref": ref,
            "stage_code": "PREPARATORY",
            "grade_code": "G06_PRE",
            "subject_code": scode,
            "year": str(yr),
            "round_code": detect_round_code(txt),
            "title_ar": item.get("title_ar"),
            "source_name": item.get("source_name"),
            "source_page_url": item.get("source_url") if is_ase else item.get("url"),
            "urls": urls,
            "kind_tag": "EXAM",
        })

    # 2C. IraqEdu G03_INT missing years (2016, 2017, 2018, 2022, 2023) + extra chapter_solutions & intensive_reviews
    iqe_candidates: list[tuple[str, dict]] = []
    iqe_g3_years: dict[int, int] = {}
    for item in iqe_all.get("ministerial_with_solutions", []):
        if item["id"] in existing_exam_ids_in_ocr:
            continue
        yr = item.get("year")
        if not yr or yr < 2016 or yr > 2025:
            continue
        gc, _ = detect_grade_branch(item.get("title_ar") or "")
        if gc == "G03_INT" and (gc, int(yr)) not in have_grade_year and iqe_g3_years.get(int(yr), 0) < 2:
            iqe_g3_years[int(yr)] = iqe_g3_years.get(int(yr), 0) + 1
            iqe_candidates.append(("MINISTERIAL", item))
    for item in iqe_all.get("chapter_solutions", [])[5:13]:
        if item["id"] not in existing_exam_ids_in_ocr:
            iqe_candidates.append(("CHAPTER_SOLUTION", item))
    for item in iqe_all.get("intensive_reviews", [])[5:13]:
        if item["id"] not in existing_exam_ids_in_ocr:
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

    print(f"[Batch 3] Scraping {len(iqe_candidates)} IraqEdu G03_INT missing years + solutions/reviews...")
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

    print(f"[Batch 3] Downloading {len(page_download_tasks)} exam/solution pages across {len(exam_jobs_meta)} papers...")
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
    # 3. ADDITIONAL MLAZEM ACROSS SUBJECTS (ARABIC, MATH, ENGLISH, PHYSICS, CHEMISTRY, BIOLOGY)
    # ------------------------------------------------------------------
    existing_mlz_names = {p.name for p in ARCHIVE_DIR.rglob("MLZ-*.pdf")}
    mlz_candidates: list[dict] = []
    mlz_per_grade: dict[str, int] = {}
    for item in mlizm_catalog:
        gc = item.get("grade_code")
        lbl = item.get("subject_label") or ""
        if gc not in STAGE_FOR_GRADE or "ملزمة" not in lbl:
            continue
        scode = detect_subject_code(lbl)
        if scode not in {"ARABIC", "ENGLISH", "MATH", "PHYSICS", "CHEMISTRY", "BIOLOGY", "SCIENCE"}:
            continue
        slug_host = urllib.parse.urlsplit(item["source_url"]).netloc.split(".")[0]
        fname = f"MLZ-{gc}-{slug_host}.pdf"
        if fname in existing_mlz_names or mlz_per_grade.get(gc, 0) >= 2:
            continue
        mlz_per_grade[gc] = mlz_per_grade.get(gc, 0) + 1
        mlz_candidates.append(item)

    mlz_downloaded: list[dict[str, Any]] = []
    for item in mlz_candidates[:14]:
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
        pdf_bytes, dl_err = fetch_url_bytes(dl_url, timeout=35, max_bytes=60 * 1024 * 1024)
        if dl_err or not pdf_bytes or detect_binary_kind(pdf_bytes) != "pdf":
            failures.append({"source": item["source_name"], "id": drives[0], "url": dl_url, "reason": dl_err or "Non-PDF Drive response"})
            continue
        gc = item["grade_code"]
        stage = STAGE_FOR_GRADE[gc]
        scode = detect_subject_code(item.get("subject_label") or "")
        dest_dir = ARCHIVE_DIR / stage / gc / scode / "2026" / "MLAZEM_SUMMARY"
        dest_dir.mkdir(parents=True, exist_ok=True)
        slug_host = urllib.parse.urlsplit(page_url).netloc.split(".")[0]
        dest = dest_dir / f"MLZ-{gc}-{slug_host}.pdf"
        dest.write_bytes(pdf_bytes)
        mlz_downloaded.append({
            "grade_code": gc,
            "subject_code": scode,
            "subject_label": item.get("subject_label"),
            "source_page_url": page_url,
            "download_url": dl_url,
            "local_path": str(dest.relative_to(ROOT)),
            "size_bytes": len(pdf_bytes),
            "sha256": sha256_bytes(pdf_bytes),
            "page_count": count_pdf_pages_gs(dest),
            "classification": "مصدر غير رسمي يحتاج مراجعة",
        })

    archive_files = [p for p in ARCHIVE_DIR.rglob("*") if p.is_file()]
    db_counts = {
        "textbooks_catalog_rows": conn.execute("SELECT COUNT(*) FROM Textbooks").fetchone()[0],
        "textbooks_verified_on_disk": conn.execute("SELECT COUNT(*) FROM Textbooks WHERE local_path IS NOT NULL AND local_path != ''").fetchone()[0],
        "textbook_chapters_extracted": conn.execute("SELECT COUNT(*) FROM TextbookChapters").fetchone()[0],
        "exams_catalog_rows": conn.execute("SELECT COUNT(*) FROM Exams").fetchone()[0],
        "ocr_jobs_total": conn.execute("SELECT COUNT(*) FROM OcrJobs").fetchone()[0],
        "ocr_jobs_needs_review": conn.execute("SELECT COUNT(*) FROM OcrJobs WHERE status = 'NEEDS_REVIEW'").fetchone()[0],
        "ocr_exams_linked": conn.execute("SELECT COUNT(DISTINCT exam_id) FROM OcrJobs WHERE exam_id IS NOT NULL").fetchone()[0],
        "questions_extracted": conn.execute("SELECT COUNT(*) FROM Questions").fetchone()[0],
        "answers_count": conn.execute("SELECT COUNT(*) FROM Answers").fetchone()[0],
        "questions_published": conn.execute("SELECT COUNT(*) FROM Questions WHERE verification_level = 'OFFICIAL_VERIFIED'").fetchone()[0],
    }
    conn.close()

    with open(ROOT / "data" / "processed" / "batch3_exam_downloads_manifest.json", "w", encoding="utf-8") as f:
        json.dump({"generated_at": datetime.now(timezone.utc).isoformat(), "items": downloaded_exam_files}, f, ensure_ascii=False, indent=2)
    with open(ROOT / "data" / "processed" / "batch3_mlazem_extractions.json", "w", encoding="utf-8") as f:
        json.dump({"generated_at": datetime.now(timezone.utc).isoformat(), "items": mlz_downloaded}, f, ensure_ascii=False, indent=2)
    with open(ROOT / "data" / "reports" / "batch3_download_failures.json", "w", encoding="utf-8") as f:
        json.dump({"generated_at": datetime.now(timezone.utc).isoformat(), "total_failures": len(failures), "items": failures}, f, ensure_ascii=False, indent=2)

    report = {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "batch": "BATCH_3",
        "batch3_results": {
            "remaining_textbooks_downloaded": tb_downloaded_count,
            "chapters_inserted_this_batch": chapters_inserted,
            "textbooks_nfkc_txt_files_ready": extracted_txt_files,
            "exam_papers_downloaded_this_batch": len({x["external_ref"] for x in downloaded_exam_files}),
            "exam_pages_downloaded_this_batch": len(downloaded_exam_files),
            "mlazem_pdfs_downloaded_this_batch": len(mlz_downloaded),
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
    with open(ROOT / "data" / "reports" / "batch3_verification_report.json", "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=2)
    return report


if __name__ == "__main__":
    res = run_batch3()
    print(json.dumps(res, ensure_ascii=False, indent=2))
