#!/usr/bin/env python3
"""
Database Initializer & Real Data Loader (PROMPT 02)
- Creates backend/db/iraqi_education.db from SQL migrations and ingests ONLY real Phase 1 data (/data/).
- Creates a strictly separate test database backend/db/iraqi_education_test.db for automated tests.
"""
import json
import os
import re
import sqlite3
import unicodedata

REAL_DB_PATH = "backend/db/iraqi_education.db"
TEST_DB_PATH = "backend/db/iraqi_education_test.db"

from backend.admin_rbac import ensure_admin_portal_schema_and_seeds

MIGRATIONS = [
    "contracts/migrations/001_core_schema.sql",
    "contracts/migrations/002_fts_and_indexes.sql",
    "contracts/migrations/003_admin_control_center.sql",
    "contracts/migrations/004_ocr_and_sync.sql",
    "contracts/migrations/005_national_leaderboard_and_anticheat.sql",
]


def normalize_arabic(text: str) -> str:
    if not text:
        return ""
    s = unicodedata.normalize("NFKC", text)
    # Remove Arabic diacritics (tashkeel) and tatweel
    s = re.sub(r"[\u064B-\u065F\u0670\u0640]", "", s)
    # Normalize Alef, Teh Marbuta, Alef Maksura
    s = re.sub(r"[أإآ]", "ا", s)
    s = s.replace("ى", "ي").replace("ة", "ه")
    return re.sub(r"\s+", " ", s).strip()


def apply_migrations(conn: sqlite3.Connection) -> None:
    conn.execute("PRAGMA journal_mode = WAL;")
    conn.execute("PRAGMA foreign_keys = ON;")
    for mig in MIGRATIONS:
        with open(mig, "r", encoding="utf-8") as f:
            conn.executescript(f.read())
    ensure_admin_portal_schema_and_seeds(conn)
    from backend.leaderboard_engine import seed_default_competitions
    seed_default_competitions(conn)


def seed_reference_taxonomy(conn: sqlite3.Connection) -> dict:
    stages = [
        ("PRIMARY", "المرحلة الابتدائية", 1, 1),
        ("INTERMEDIATE", "المرحلة المتوسطة", 2, 1),
        ("PREPARATORY", "المرحلة الإعدادية", 3, 1),
    ]
    conn.executemany(
        "INSERT OR IGNORE INTO EducationalStages(code, name_ar, sort_order, is_active) VALUES (?, ?, ?, ?)",
        stages,
    )
    stage_ids = dict(conn.execute("SELECT code, id FROM EducationalStages").fetchall())

    grades = [
        (stage_ids["PRIMARY"], "G01_PRI", "الأول الابتدائي", 1, 0, 0),
        (stage_ids["PRIMARY"], "G02_PRI", "الثاني الابتدائي", 2, 0, 0),
        (stage_ids["PRIMARY"], "G03_PRI", "الثالث الابتدائي", 3, 0, 0),
        (stage_ids["PRIMARY"], "G04_PRI", "الرابع الابتدائي", 4, 0, 0),
        (stage_ids["PRIMARY"], "G05_PRI", "الخامس الابتدائي", 5, 0, 0),
        (stage_ids["PRIMARY"], "G06_PRI", "السادس الابتدائي", 6, 1, 1),
        (stage_ids["INTERMEDIATE"], "G01_INT", "الأول المتوسط", 7, 0, 1),
        (stage_ids["INTERMEDIATE"], "G02_INT", "الثاني المتوسط", 8, 0, 1),
        (stage_ids["INTERMEDIATE"], "G03_INT", "الثالث المتوسط", 9, 1, 1),
        (stage_ids["PREPARATORY"], "G04_PRE", "الرابع الإعدادي", 10, 0, 1),
        (stage_ids["PREPARATORY"], "G05_PRE", "الخامس الإعدادي", 11, 0, 1),
        (stage_ids["PREPARATORY"], "G06_PRE", "السادس الإعدادي", 12, 1, 1),
    ]
    conn.executemany(
        "INSERT OR IGNORE INTO Grades(stage_id, code, name_ar, sort_order, is_ministerial, is_active) VALUES (?, ?, ?, ?, ?, ?)",
        grades,
    )
    grade_rows = conn.execute("SELECT code, id, stage_id FROM Grades").fetchall()
    grade_ids = {r[0]: r[1] for r in grade_rows}
    grade_stage = {r[0]: r[2] for r in grade_rows}

    branches = [
        ("GENERAL", "عام"),
        ("SCIENTIFIC", "علمي"),
        ("LITERARY", "أدبي"),
        ("BIOLOGICAL", "أحيائي"),
        ("APPLIED", "تطبيقي"),
    ]
    conn.executemany("INSERT OR IGNORE INTO Branches(code, name_ar) VALUES (?, ?)", branches)
    branch_ids = dict(conn.execute("SELECT code, id FROM Branches").fetchall())

    subjects = [
        ("ISLAMIC", "التربية الإسلامية", "Islamic Education", "mosque"),
        ("ARABIC", "اللغة العربية", "Arabic Language", "menu_book"),
        ("ENGLISH", "اللغة الإنكليزية", "English Language", "translate"),
        ("MATH", "الرياضيات", "Mathematics", "calculate"),
        ("SCIENCE", "العلوم", "Science", "science"),
        ("PHYSICS", "الفيزياء", "Physics", "bolt"),
        ("CHEMISTRY", "الكيمياء", "Chemistry", "biotech"),
        ("BIOLOGY", "الأحياء", "Biology", "genetics"),
        ("SOCIAL", "الاجتماعيات", "Social Studies", "public"),
        ("HISTORY", "التاريخ", "History", "history_edu"),
        ("GEOGRAPHY", "الجغرافية", "Geography", "map"),
        ("ECONOMICS", "الاقتصاد", "Economics", "payments"),
        ("COMPUTER", "الحاسوب", "Computer Science", "computer"),
        ("FRENCH", "اللغة الفرنسية", "French Language", "language"),
        ("KURDISH", "اللغة الكردية", "Kurdish Language", "language"),
        ("OTHER", "مواد أخرى", "Other", "folder"),
    ]
    conn.executemany(
        "INSERT OR IGNORE INTO Subjects(code, name_ar, name_en, icon_key) VALUES (?, ?, ?, ?)",
        subjects,
    )
    subject_ids = dict(conn.execute("SELECT code, id FROM Subjects").fetchall())

    years = []
    for y in range(2015, 2027):
        years.append((f"{y}-{y+1}", y, y + 1, 1 if y == 2025 else 0))
    conn.executemany(
        "INSERT OR IGNORE INTO AcademicYears(label, start_year, end_year, is_current) VALUES (?, ?, ?, ?)",
        years,
    )
    year_ids = dict(conn.execute("SELECT start_year, id FROM AcademicYears").fetchall())

    rounds = [
        ("PRELIMINARY", "التمهيدي", 1),
        ("FIRST_ROUND", "الدور الأول", 2),
        ("SECOND_ROUND", "الدور الثاني", 3),
        ("THIRD_ROUND", "الدور الثالث", 4),
        ("OUTSIDE_IRAQ", "خارج العراق", 5),
        ("MIDYEAR", "نصف السنة", 6),
        ("MONTHLY", "شهري", 7),
        ("GENERAL", "عام", 8),
    ]
    conn.executemany(
        "INSERT OR IGNORE INTO ExamRounds(code, name_ar, sort_order) VALUES (?, ?, ?)",
        rounds,
    )
    round_ids = dict(conn.execute("SELECT code, id FROM ExamRounds").fetchall())

    sources = [
        ("SRC-HALTAELAM-BOOKS", "طلاب العراق — الكتب المنهجية", "المديرية العامة للمناهج (عبر haltaelam.com)", "https://book.haltaelam.com/", None, "مصدر تعليمي موثوق", None, "نسخة وزارة التربية العراقية المنشورة مجاناً"),
        ("SRC-HALTAELAM-QUS", "طلاب العراق — أرشيف الأسئلة", "أرشيف الامتحانات العراقية (qus.haltaelam.com)", "https://qus.haltaelam.com/", None, "مصدر تعليمي موثوق", None, "نسخ أوراق الامتحانات المتاحة للطلبة"),
        ("SRC-ASELATNA", "أسئلتنا التعليمية", "أسئلتنا التعليمية (aselatna.com)", "https://www.aselatna.com/", None, "مصدر تعليمي موثوق", None, "أرشيف الأسئلة الوزارية المصورة"),
        ("SRC-IRAQEDU", "المساعد التعليمي", "المساعد التعليمي (iraqedu.net)", "https://iraqedu.net/", None, "مصدر تعليمي موثوق", None, "فهرس الأسئلة الوزارية والحلول — للإسناد المرجعي"),
        ("SRC-IRAQEDU-REVIEWS", "المساعد التعليمي — المراجعات", "مراجعات ومرشحات مدرسين (iraqedu.net)", "https://iraqedu.net/", None, "مصدر غير رسمي يحتاج مراجعة", None, "ملخصات ومراجعات غير رسمية"),
    ]
    conn.executemany(
        "INSERT OR IGNORE INTO Sources(code, source_name, authority_name, source_url, original_filename, classification, file_sha256, usage_rights) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
        sources,
    )
    source_ids = dict(conn.execute("SELECT code, id FROM Sources").fetchall())

    return {
        "stage_ids": stage_ids,
        "grade_ids": grade_ids,
        "grade_stage": grade_stage,
        "branch_ids": branch_ids,
        "subject_ids": subject_ids,
        "year_ids": year_ids,
        "round_ids": round_ids,
        "source_ids": source_ids,
    }


SUBJECT_KEYWORDS = [
    ("ISLAMIC", ["الاسلامية", "الإسلامية", "القرآن", "اسلامية", "islamic"]),
    ("ARABIC", ["العربية", "عربي", "القواعد", "الادب", "القراءة", "arabic"]),
    ("ENGLISH", ["الانكليزية", "الإنكليزية", "انكليزي", "english"]),
    ("MATH", ["الرياضيات", "رياضيات", "math"]),
    ("SCIENCE", ["العلوم", "علوم", "science"]),
    ("PHYSICS", ["الفيزياء", "فيزياء", "physics"]),
    ("CHEMISTRY", ["الكيمياء", "كيمياء", "chemistry"]),
    ("BIOLOGY", ["الأحياء", "الاحياء", "احياء", "أحياء", "biology"]),
    ("SOCIAL", ["الاجتماعيات", "اجتماعيات"]),
    ("HISTORY", ["التاريخ", "تاريخ"]),
    ("GEOGRAPHY", ["الجغرافية", "الجغرافيا", "جغرافية", "جغرافيا"]),
    ("ECONOMICS", ["الاقتصاد", "اقتصاد"]),
    ("COMPUTER", ["الحاسوب", "حاسوب"]),
    ("FRENCH", ["الفرنسية", "فرنسي", "french"]),
    ("KURDISH", ["الكردية", "كردي"]),
]


def detect_subject_code(text: str) -> str:
    t = (text or "").lower()
    for code, kws in SUBJECT_KEYWORDS:
        if any(k in t for k in kws):
            return code
    return "OTHER"


def detect_grade_branch(text: str) -> tuple[str | None, str]:
    t = text or ""
    branch = "GENERAL"
    if any(k in t for k in ["الأحيائي", "الاحيائي", "احيائي"]):
        branch = "BIOLOGICAL"
    elif any(k in t for k in ["التطبيقي", "تطبيقي"]):
        branch = "APPLIED"
    elif any(k in t for k in ["العلمي", "علمي", "6s", "4s", "5s"]):
        branch = "SCIENTIFIC"
    elif any(k in t for k in ["الأدبي", "الادبي", "ادبي", "6l", "4l", "5l"]):
        branch = "LITERARY"

    if any(k in t for k in ["السادس الابتدائي", "سادس ابتدائي", "6p"]):
        return "G06_PRI", "GENERAL"
    if any(k in t for k in ["الاول المتوسط", "الأول المتوسط", "اول متوسط", "1m"]):
        return "G01_INT", "GENERAL"
    if any(k in t for k in ["الثاني المتوسط", "ثاني متوسط", "2m"]):
        return "G02_INT", "GENERAL"
    if any(k in t for k in ["الثالث المتوسط", "ثالث متوسط", "3m"]):
        return "G03_INT", "GENERAL"
    if any(k in t for k in ["الرابع العلمي", "الرابع الادبي", "الرابع الأدبي", "الرابع الاعدادي", "الرابع الإعدادي", "4s", "4l"]):
        return "G04_PRE", branch if branch in ("SCIENTIFIC", "LITERARY") else "SCIENTIFIC"
    if any(k in t for k in ["الخامس العلمي", "الخامس الادبي", "الخامس الأدبي", "الخامس الاعدادي", "الخامس الإعدادي", "5s", "5l"]):
        return "G05_PRE", branch if branch in ("SCIENTIFIC", "LITERARY") else "SCIENTIFIC"
    if any(k in t for k in ["السادس العلمي", "السادس الادبي", "السادس الأدبي", "السادس الاعدادي", "السادس الإعدادي", "الاحيائي", "الأحيائي", "التطبيقي", "سادس علمي", "سادس ادبي", "6s", "6l"]):
        return "G06_PRE", branch if branch != "GENERAL" else "SCIENTIFIC"
    return None, branch


def detect_round_code(text: str) -> str:
    t = text or ""
    if "تمهيدي" in t or "-tm" in t:
        return "PRELIMINARY"
    if "الثالث" in t or "-d3" in t:
        return "THIRD_ROUND"
    if "الثاني" in t or "-d2" in t:
        return "SECOND_ROUND"
    if "الأول" in t or "الاول" in t or "-d1" in t:
        return "FIRST_ROUND"
    if "خارج" in t:
        return "OUTSIDE_IRAQ"
    if "نصف السنة" in t or "mid" in t:
        return "MIDYEAR"
    if "شهري" in t or "mon" in t:
        return "MONTHLY"
    return "GENERAL"


def get_or_create_curriculum(conn: sqlite3.Connection, ref: dict, gcode: str, bcode: str, scode: str, year: int) -> int:
    start_year = year if year in ref["year_ids"] else 2025
    gid = ref["grade_ids"][gcode]
    bid = ref["branch_ids"][bcode]
    sid = ref["subject_ids"][scode]
    yid = ref["year_ids"][start_year]
    ccode = f"CUR-{gcode}-{bcode}-{scode}-{start_year}-V1"
    row = conn.execute("SELECT id FROM Curricula WHERE code = ?", (ccode,)).fetchone()
    if row:
        return row[0]
    conn.execute(
        """INSERT INTO Curricula(code, grade_id, branch_id, subject_id, academic_year_id, version_number, effective_from_year, is_active)
           VALUES (?, ?, ?, ?, ?, 1, ?, 1)""",
        (ccode, gid, bid, sid, yid, start_year),
    )
    return conn.execute("SELECT id FROM Curricula WHERE code = ?", (ccode,)).fetchone()[0]


def ingest_real_phase1_data(conn: sqlite3.Connection, ref: dict) -> dict:
    # Load Ghostscript extractions keyed by textbook_id
    ext_map = {}
    if os.path.exists("data/processed/textbook_extractions.json"):
        with open("data/processed/textbook_extractions.json", "r", encoding="utf-8") as f:
            for e in json.load(f).get("items", []):
                ext_map[e["textbook_id"]] = e

    tb_count = 0
    if os.path.exists("data/catalog/textbooks_catalog.json"):
        with open("data/catalog/textbooks_catalog.json", "r", encoding="utf-8") as f:
            tb_items = json.load(f).get("items", [])
        for item in tb_items:
            gcode = item["grade_code"]
            bcode = item["branch_code"]
            scode = detect_subject_code(item.get("subject_label", "") + " " + item.get("book_title_ar", ""))
            eyear = item.get("edition_year") or 2025
            cur_id = get_or_create_curriculum(conn, ref, gcode, bcode, scode, eyear)
            fv = item.get("file_verification") or {}
            ext = ext_map.get(item["id"], {})
            vlevel = "SOURCE_ATTACHED" if item.get("verification_status") == "VERIFIED_PDF" else "NEEDS_REVIEW"
            conn.execute(
                """INSERT OR IGNORE INTO Textbooks
                   (external_ref, curriculum_id, title_ar, edition_year, page_count, pdf_url, local_path, file_size_bytes, sha256, source_id, verification_level)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                (
                    item["id"],
                    cur_id,
                    item.get("book_title_ar") or item.get("subject_label"),
                    eyear,
                    ext.get("page_count"),
                    item.get("download_url") or item.get("source_page_url"),
                    fv.get("local_path"),
                    fv.get("size_bytes") or fv.get("declared_bytes"),
                    fv.get("sha256"),
                    ref["source_ids"]["SRC-HALTAELAM-BOOKS"],
                    vlevel,
                ),
            )
            tb_count += 1

    exam_count = 0
    # 1. qus.haltaelam.com exams
    if os.path.exists("data/catalog/qus_exams_catalog.json"):
        with open("data/catalog/qus_exams_catalog.json", "r", encoding="utf-8") as f:
            for item in json.load(f).get("items", []):
                gcode, bcode = detect_grade_branch((item.get("grade_ar") or "") + " " + (item.get("title_ar") or "") + " " + item.get("slug", ""))
                if not gcode:
                    continue
                scode = detect_subject_code((item.get("subject_ar") or "") + " " + (item.get("title_ar") or ""))
                yr = item.get("year") or 2025
                cur_id = get_or_create_curriculum(conn, ref, gcode, bcode, scode, yr)
                rcode = detect_round_code((item.get("round_ar") or "") + " " + item.get("slug", ""))
                cat_map = {
                    "ministerial_exam": "MINISTERIAL",
                    "school_final_exam": "FINAL",
                    "school_midyear_exam": "MIDYEAR",
                    "school_monthly_exam": "MONTHLY",
                }
                ecat = cat_map.get(item.get("category"), "MINISTERIAL")
                imgs = item.get("image_urls") or []
                conn.execute(
                    """INSERT OR IGNORE INTO Exams
                       (external_ref, stage_id, grade_id, branch_id, subject_id, curriculum_id, academic_year_id, exam_year, round_id, exam_category, title_ar, paper_url, source_id, verification_level)
                       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    (
                        "QUS-" + item["slug"],
                        ref["grade_stage"][gcode],
                        ref["grade_ids"][gcode],
                        ref["branch_ids"][bcode],
                        ref["subject_ids"][scode],
                        cur_id,
                        ref["year_ids"].get(yr),
                        item.get("year"),
                        ref["round_ids"][rcode],
                        ecat,
                        item.get("title_ar") or item["slug"],
                        imgs[0] if imgs else item.get("url"),
                        ref["source_ids"]["SRC-HALTAELAM-QUS"],
                        "SOURCE_ATTACHED" if imgs else "NEEDS_REVIEW",
                    ),
                )
                exam_count += 1

    # 2. aselatna.com ministerial archive
    if os.path.exists("data/catalog/aselatna_ministerial.json"):
        with open("data/catalog/aselatna_ministerial.json", "r", encoding="utf-8") as f:
            for item in json.load(f).get("items", []):
                txt = (item.get("title_ar") or "") + " " + " ".join(item.get("labels", []))
                gcode, bcode = detect_grade_branch(txt)
                if not gcode:
                    continue
                scode = detect_subject_code(txt)
                yr = item.get("year") or 2023
                cur_id = get_or_create_curriculum(conn, ref, gcode, bcode, scode, yr)
                rcode = detect_round_code(txt)
                imgs = item.get("image_urls") or []
                conn.execute(
                    """INSERT OR IGNORE INTO Exams
                       (external_ref, stage_id, grade_id, branch_id, subject_id, curriculum_id, academic_year_id, exam_year, round_id, exam_category, title_ar, paper_url, source_id, verification_level)
                       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'MINISTERIAL', ?, ?, ?, ?)""",
                    (
                        "ASE-" + str(item["id"]),
                        ref["grade_stage"][gcode],
                        ref["grade_ids"][gcode],
                        ref["branch_ids"][bcode],
                        ref["subject_ids"][scode],
                        cur_id,
                        ref["year_ids"].get(yr),
                        item.get("year"),
                        ref["round_ids"][rcode],
                        item.get("title_ar"),
                        imgs[0] if imgs else item.get("source_url"),
                        ref["source_ids"]["SRC-ASELATNA"],
                        "SOURCE_ATTACHED" if imgs else "NEEDS_REVIEW",
                    ),
                )
                exam_count += 1

    # 3. iraqedu.net ministerial + reviews
    if os.path.exists("data/catalog/iraqedu_solutions_and_reviews.json"):
        with open("data/catalog/iraqedu_solutions_and_reviews.json", "r", encoding="utf-8") as f:
            iqe = json.load(f)
        for item in iqe.get("ministerial_with_solutions", []):
            txt = item.get("title_ar") or ""
            gcode, bcode = detect_grade_branch(txt)
            if not gcode:
                continue
            scode = detect_subject_code(txt)
            yr = item.get("year") or 2024
            cur_id = get_or_create_curriculum(conn, ref, gcode, bcode, scode, yr)
            rcode = detect_round_code(txt)
            conn.execute(
                """INSERT OR IGNORE INTO Exams
                   (external_ref, stage_id, grade_id, branch_id, subject_id, curriculum_id, academic_year_id, exam_year, round_id, exam_category, title_ar, paper_url, official_solution_url, source_id, verification_level)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'MINISTERIAL', ?, ?, ?, ?, 'SOURCE_ATTACHED')""",
                (
                    item["id"],
                    ref["grade_stage"][gcode],
                    ref["grade_ids"][gcode],
                    ref["branch_ids"][bcode],
                    ref["subject_ids"][scode],
                    cur_id,
                    ref["year_ids"].get(yr),
                    item.get("year"),
                    ref["round_ids"][rcode],
                    txt,
                    item.get("source_url"),
                    item.get("source_url") if item.get("has_official_solution_marker") else None,
                    ref["source_ids"]["SRC-IRAQEDU"],
                ),
            )
            exam_count += 1

        for item in iqe.get("intensive_reviews", []):
            txt = item.get("title_ar") or ""
            gcode, bcode = detect_grade_branch(txt)
            if not gcode:
                continue
            scode = detect_subject_code(txt)
            yr = item.get("year") or 2025
            cur_id = get_or_create_curriculum(conn, ref, gcode, bcode, scode, yr)
            conn.execute(
                """INSERT OR IGNORE INTO Exams
                   (external_ref, stage_id, grade_id, branch_id, subject_id, curriculum_id, academic_year_id, exam_year, round_id, exam_category, title_ar, paper_url, source_id, verification_level)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'REVIEW_CANDIDATE', ?, ?, ?, 'NEEDS_REVIEW')""",
                (
                    item["id"] + "-REV",
                    ref["grade_stage"][gcode],
                    ref["grade_ids"][gcode],
                    ref["branch_ids"][bcode],
                    ref["subject_ids"][scode],
                    cur_id,
                    ref["year_ids"].get(yr),
                    item.get("year"),
                    ref["round_ids"]["GENERAL"],
                    txt,
                    item.get("source_url"),
                    ref["source_ids"]["SRC-IRAQEDU-REVIEWS"],
                ),
            )
            exam_count += 1

    conn.commit()
    return {"textbooks_inserted": tb_count, "exams_inserted": exam_count}


def init_database(db_path: str, load_real_data: bool = True) -> dict:
    os.makedirs(os.path.dirname(db_path), exist_ok=True)
    if os.path.exists(db_path):
        os.remove(db_path)
    conn = sqlite3.connect(db_path)
    try:
        apply_migrations(conn)
        ref = seed_reference_taxonomy(conn)
        stats = {"textbooks_inserted": 0, "exams_inserted": 0}
        if load_real_data:
            stats = ingest_real_phase1_data(conn, ref)
        conn.commit()
        return stats
    finally:
        conn.close()


def main():
    real_stats = init_database(REAL_DB_PATH, load_real_data=True)
    print(f"Initialized REAL DB ({REAL_DB_PATH}): {real_stats}")
    test_stats = init_database(TEST_DB_PATH, load_real_data=False)
    print(f"Initialized SEPARATED TEST DB ({TEST_DB_PATH}): {test_stats}")


if __name__ == "__main__":
    main()
