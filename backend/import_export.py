#!/usr/bin/env python3
"""
Import / Export Engine for Iraqi Education Platform (PROMPT 02)
Supports:
  - JSON (Batch Question Import & Export)
  - CSV (UTF-8 BOM Arabic-safe Import & Export)
  - Excel (.xlsx OpenXML pure-Python Reader & Writer)
  - PDF (Ghostscript PDF registration/text extraction & PDF export)
  - Images (PNG/JPEG/WEBP dimension & SHA-256 registration into QuestionImages/AnswerImages)
Security: Parameterized SQL only; strict path confinement for file operations.
"""
import csv
import hashlib
import io
import json
import os
import sqlite3
import struct
import subprocess
import xml.etree.ElementTree as ET
import zipfile
from xml.sax.saxutils import escape

from backend.db_init import normalize_arabic

VALID_QUESTION_TYPES = {
    "MCQ", "TRUE_FALSE", "FILL_BLANK", "DEFINITION", "REASONING",
    "COMPARISON", "MATH_PROBLEM", "CHEMISTRY_PROBLEM", "ESSAY",
    "DIAGRAM_LABELING", "TABLE_BASED", "MULTI_PART",
}


def safe_resolve_inside(base_dir: str, candidate_path: str) -> str:
    base_real = os.path.realpath(base_dir)
    target_real = os.path.realpath(candidate_path)
    if target_real != base_real and not target_real.startswith(base_real + os.sep):
        raise ValueError("Path escapes allowed base directory")
    return target_real


def inspect_image_bytes(data: bytes) -> tuple[int | None, int | None, str]:
    if data.startswith(b"\x89PNG\r\n\x1a\n") and len(data) >= 24:
        w, h = struct.unpack(">II", data[16:24])
        return w, h, "PNG"
    if data.startswith(b"\xff\xd8"):
        i = 2
        while i < len(data) - 9:
            if data[i] != 0xFF:
                i += 1
                continue
            marker = data[i + 1]
            if marker in (0xC0, 0xC1, 0xC2):
                h, w = struct.unpack(">HH", data[i + 5:i + 9])
                return w, h, "JPEG"
            if marker in (0xD8, 0xD9, 0x01) or (0xD0 <= marker <= 0xD7):
                i += 2
                continue
            seg_len = struct.unpack(">H", data[i + 2:i + 4])[0]
            i += 2 + seg_len
        return None, None, "JPEG"
    if data.startswith(b"RIFF") and b"WEBP" in data[:16]:
        return None, None, "WEBP"
    raise ValueError("Unsupported or invalid image file header")


def batch_import_questions(conn: sqlite3.Connection, items: list[dict], actor_admin_id: int | None = None, is_test_data: int = 0) -> dict:
    """Atomically import a batch of structured questions with options, answers, images, and curriculum mappings."""
    inserted_ids = []
    # Pre-load lookup maps
    grades = dict(conn.execute("SELECT code, id FROM Grades").fetchall())
    grade_stages = dict(conn.execute("SELECT code, stage_id FROM Grades").fetchall())
    branches = dict(conn.execute("SELECT code, id FROM Branches").fetchall())
    subjects = dict(conn.execute("SELECT code, id FROM Subjects").fetchall())
    rounds = dict(conn.execute("SELECT code, id FROM ExamRounds").fetchall())
    sources = dict(conn.execute("SELECT code, id FROM Sources").fetchall())
    years = dict(conn.execute("SELECT start_year, id FROM AcademicYears").fetchall())

    with conn:
        for idx, row in enumerate(items):
            qtype = row.get("question_type")
            if qtype not in VALID_QUESTION_TYPES:
                raise ValueError(f"Row {idx}: invalid question_type '{qtype}'")
            gcode = row.get("grade_code")
            bcode = row.get("branch_code", "GENERAL")
            scode = row.get("subject_code")
            src_code = row.get("source_code")
            qtext = (row.get("question_text_ar") or "").strip()
            if not qtext:
                raise ValueError(f"Row {idx}: missing question_text_ar")
            if gcode not in grades or bcode not in branches or scode not in subjects or src_code not in sources:
                raise ValueError(f"Row {idx}: invalid foreign key code (grade/branch/subject/source)")

            rcode = row.get("round_code")
            rid = rounds.get(rcode) if rcode else None
            eyear = int(row["exam_year"]) if row.get("exam_year") else None
            yid = years.get(eyear) if eyear else None

            parent_id = None
            if row.get("parent_external_ref"):
                p_row = conn.execute("SELECT id FROM Questions WHERE external_ref = ?", (row["parent_external_ref"],)).fetchone()
                if p_row:
                    parent_id = p_row[0]

            cur_id = row.get("curriculum_id")
            if not cur_id and eyear:
                c_row = conn.execute(
                    "SELECT id FROM Curricula WHERE grade_id=? AND branch_id=? AND subject_id=? AND effective_from_year<=? ORDER BY effective_from_year DESC, version_number DESC LIMIT 1",
                    (grades[gcode], branches[bcode], subjects[scode], eyear),
                ).fetchone()
                cur_id = c_row[0] if c_row else None

            vlevel = row.get("verification_level", "SOURCE_ATTACHED")
            cur = conn.execute(
                """INSERT INTO Questions
                   (external_ref, stage_id, grade_id, branch_id, subject_id, curriculum_id,
                    topic_ar, academic_year_id, exam_year, round_id, question_number, part_label,
                    parent_question_id, question_type, question_text_ar, question_text_normalized,
                    math_latex, chemistry_formula, table_json, marks, difficulty, source_id,
                    verification_level, is_test_data)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                (
                    row.get("external_ref"),
                    grade_stages[gcode],
                    grades[gcode],
                    branches[bcode],
                    subjects[scode],
                    cur_id,
                    row.get("topic_ar"),
                    yid,
                    eyear,
                    rid,
                    row.get("question_number"),
                    row.get("part_label"),
                    parent_id,
                    qtype,
                    qtext,
                    normalize_arabic(qtext),
                    row.get("math_latex"),
                    row.get("chemistry_formula"),
                    json.dumps(row["table_json"], ensure_ascii=False) if isinstance(row.get("table_json"), (dict, list)) else row.get("table_json"),
                    float(row.get("marks", 1.0)),
                    row.get("difficulty", "MEDIUM"),
                    sources[src_code],
                    vlevel,
                    1 if is_test_data else 0,
                ),
            )
            qid = cur.lastrowid
            inserted_ids.append(qid)

            if cur_id:
                conn.execute(
                    "INSERT OR IGNORE INTO QuestionCurriculumMappings(question_id, curriculum_id, relevance_status) VALUES (?, ?, 'INCLUDED')",
                    (qid, cur_id),
                )

            for o_idx, opt in enumerate(row.get("options") or []):
                conn.execute(
                    "INSERT INTO QuestionOptions(question_id, option_label, option_text_ar, option_order, is_correct) VALUES (?, ?, ?, ?, ?)",
                    (qid, opt["label"], opt["text_ar"], o_idx + 1, 1 if opt.get("is_correct") else 0),
                )

            if row.get("answer_text_ar"):
                conn.execute(
                    """INSERT INTO Answers(question_id, answer_text_ar, explanation_ar, marking_rubric_ar, is_official_model_answer, source_id, verification_level)
                       VALUES (?, ?, ?, ?, ?, ?, ?)""",
                    (
                        qid,
                        row["answer_text_ar"],
                        row.get("explanation_ar"),
                        row.get("marking_rubric_ar"),
                        1 if row.get("is_official_model_answer") else 0,
                        sources[src_code],
                        vlevel,
                    ),
                )

            for img in row.get("images") or []:
                conn.execute(
                    "INSERT INTO QuestionImages(question_id, image_url, local_path, sha256, image_role, width, height, caption_ar) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    (qid, img.get("image_url"), img.get("local_path"), img.get("sha256"), img.get("image_role", "ORIGINAL_PAPER_SCAN"), img.get("width"), img.get("height"), img.get("caption_ar")),
                )

        conn.execute(
            "INSERT INTO AuditLogs(admin_id, action, entity_type, entity_id, after_json) VALUES (?, 'BATCH_IMPORT', 'QUESTION', ?, ?)",
            (actor_admin_id, f"count:{len(inserted_ids)}", json.dumps({"inserted_ids": inserted_ids})),
        )
    return {"imported_count": len(inserted_ids), "question_ids": inserted_ids}


def export_questions_json(rows: list[dict]) -> bytes:
    return json.dumps({"count": len(rows), "items": rows}, ensure_ascii=False, indent=2).encode("utf-8")


def export_questions_csv(rows: list[dict]) -> bytes:
    buf = io.StringIO()
    fields = ["id", "grade_code", "branch_code", "subject_code", "exam_year", "round_code", "question_type", "topic_ar", "question_text_ar", "answer_text_ar", "explanation_ar", "source_code", "verification_level"]
    writer = csv.DictWriter(buf, fieldnames=fields)
    writer.writeheader()
    for r in rows:
        writer.writerow({k: r.get(k, "") for k in fields})
    return buf.getvalue().encode("utf-8-sig")


def import_questions_csv(conn: sqlite3.Connection, csv_bytes: bytes, is_test_data: int = 0) -> dict:
    text = csv_bytes.decode("utf-8-sig")
    reader = csv.DictReader(io.StringIO(text))
    items = []
    for r in reader:
        items.append({
            "grade_code": r["grade_code"],
            "branch_code": r.get("branch_code") or "GENERAL",
            "subject_code": r["subject_code"],
            "exam_year": int(r["exam_year"]) if r.get("exam_year") else None,
            "round_code": r.get("round_code") or None,
            "question_type": r["question_type"],
            "topic_ar": r.get("topic_ar"),
            "question_text_ar": r["question_text_ar"],
            "answer_text_ar": r.get("answer_text_ar"),
            "explanation_ar": r.get("explanation_ar"),
            "source_code": r["source_code"],
            "verification_level": r.get("verification_level") or "SOURCE_ATTACHED",
        })
    return batch_import_questions(conn, items, is_test_data=is_test_data)


def export_questions_xlsx(rows: list[dict]) -> bytes:
    """Generate a valid OpenXML .xlsx file in pure Python (no external dependencies)."""
    headers = ["id", "grade_code", "branch_code", "subject_code", "exam_year", "round_code", "question_type", "topic_ar", "question_text_ar", "answer_text_ar", "source_code", "verification_level"]
    sheet_rows = [headers] + [[str(r.get(h, "") or "") for h in headers] for r in rows]

    def col_letter(idx: int) -> str:
        s = ""
        n = idx + 1
        while n > 0:
            n, rem = divmod(n - 1, 26)
            s = chr(65 + rem) + s
        return s

    row_xml_parts = []
    for r_i, r_vals in enumerate(sheet_rows, start=1):
        cells = []
        for c_i, val in enumerate(r_vals):
            ref = f"{col_letter(c_i)}{r_i}"
            cells.append(f'<c r="{ref}" t="inlineStr"><is><t>{escape(val)}</t></is></c>')
        row_xml_parts.append(f'<row r="{r_i}">{"".join(cells)}</row>')

    worksheet_xml = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
        f'<sheetData>{"".join(row_xml_parts)}</sheetData></worksheet>'
    )
    workbook_xml = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
        'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
        '<sheets><sheet name="Questions" sheetId="1" r:id="rId1"/></sheets></workbook>'
    )
    content_types = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
        '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
        '<Default Extension="xml" ContentType="application/xml"/>'
        '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'
        '<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>'
        '</Types>'
    )
    root_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>'
        '</Relationships>'
    )
    wb_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>'
        '</Relationships>'
    )

    out = io.BytesIO()
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as zf:
        zf.writestr("[Content_Types].xml", content_types)
        zf.writestr("_rels/.rels", root_rels)
        zf.writestr("xl/workbook.xml", workbook_xml)
        zf.writestr("xl/_rels/workbook.xml.rels", wb_rels)
        zf.writestr("xl/worksheets/sheet1.xml", worksheet_xml)
    return out.getvalue()


def import_questions_xlsx(conn: sqlite3.Connection, xlsx_bytes: bytes, is_test_data: int = 0) -> dict:
    """Parse an OpenXML .xlsx workbook (inlineStr or sharedStrings) and batch-import questions."""
    with zipfile.ZipFile(io.BytesIO(xlsx_bytes), "r") as zf:
        shared_strings = []
        if "xl/sharedStrings.xml" in zf.namelist():
            ss_root = ET.fromstring(zf.read("xl/sharedStrings.xml"))
            for si in ss_root.iter():
                if si.tag.endswith("}si"):
                    shared_strings.append("".join(t.text or "" for t in si.iter() if t.tag.endswith("}t")))

        sheet_name = next((n for n in zf.namelist() if n.startswith("xl/worksheets/sheet") and n.endswith(".xml")), None)
        if not sheet_name:
            raise ValueError("Missing worksheet in xlsx")
        root = ET.fromstring(zf.read(sheet_name))

        table = []
        for row_el in root.iter():
            if not row_el.tag.endswith("}row"):
                continue
            vals = []
            for c_el in row_el:
                ctype = c_el.attrib.get("t", "")
                val = ""
                if ctype == "inlineStr":
                    val = "".join(t.text or "" for t in c_el.iter() if t.tag.endswith("}t"))
                elif ctype == "s":
                    v_el = next((ch for ch in c_el if ch.tag.endswith("}v")), None)
                    if v_el is not None and v_el.text and v_el.text.isdigit():
                        val = shared_strings[int(v_el.text)]
                else:
                    v_el = next((ch for ch in c_el if ch.tag.endswith("}v")), None)
                    if v_el is not None and v_el.text:
                        val = v_el.text
                vals.append(val)
            table.append(vals)

    if len(table) < 2:
        return {"imported_count": 0, "question_ids": []}
    headers = table[0]
    items = []
    for row_vals in table[1:]:
        d = {headers[i]: (row_vals[i] if i < len(row_vals) else "") for i in range(len(headers))}
        items.append({
            "grade_code": d["grade_code"],
            "branch_code": d.get("branch_code") or "GENERAL",
            "subject_code": d["subject_code"],
            "exam_year": int(d["exam_year"]) if d.get("exam_year") else None,
            "round_code": d.get("round_code") or None,
            "question_type": d["question_type"],
            "topic_ar": d.get("topic_ar"),
            "question_text_ar": d["question_text_ar"],
            "answer_text_ar": d.get("answer_text_ar"),
            "source_code": d["source_code"],
            "verification_level": d.get("verification_level") or "SOURCE_ATTACHED",
        })
    return batch_import_questions(conn, items, is_test_data=is_test_data)


def export_summary_pdf(rows: list[dict], title: str = "Iraqi Education Platform Export") -> bytes:
    """Generate a valid PDF 1.4 document in pure Python (no subprocess calls)."""
    lines = [f"{title} - Total Records: {len(rows)}"]
    for r in rows[:40]:
        lines.append(
            f"ID={r.get('id')} | {r.get('grade_code')} | {r.get('subject_code')} | {r.get('exam_year') or '-'} | {r.get('question_type')}"
        )

    stream_cmds = ["BT", "/F1 10 Tf", "50 760 Td", "14 TL"]
    for idx, ln in enumerate(lines):
        safe_ln = ln.encode("latin-1", errors="replace").decode("latin-1")
        safe_ln = safe_ln.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
        if idx == 0:
            stream_cmds.append(f"({safe_ln}) Tj")
        else:
            stream_cmds.append(f"T* ({safe_ln}) Tj")
    stream_cmds.append("ET")
    stream_bytes = "\n".join(stream_cmds).encode("latin-1")

    objects = [
        b"1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
        b"2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
        b"3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>\nendobj\n",
        f"4 0 obj\n<< /Length {len(stream_bytes)} >>\nstream\n".encode("ascii") + stream_bytes + b"\nendstream\nendobj\n",
        b"5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n",
    ]

    pdf = bytearray(b"%PDF-1.4\n")
    offsets = []
    for obj in objects:
        offsets.append(len(pdf))
        pdf.extend(obj)
    xref_pos = len(pdf)
    pdf.extend(f"xref\n0 {len(objects) + 1}\n0000000000 65535 f \n".encode("ascii"))
    for off in offsets:
        pdf.extend(f"{off:010d} 00000 n \n".encode("ascii"))
    pdf.extend(f"trailer\n<< /Size {len(objects) + 1} /Root 1 0 R >>\nstartxref\n{xref_pos}\n%%EOF\n".encode("ascii"))
    return bytes(pdf)


def import_pdf_metadata(conn: sqlite3.Connection, pdf_bytes: bytes, source_code: str, curriculum_id: int, title_ar: str, edition_year: int) -> dict:
    if not pdf_bytes.startswith(b"%PDF"):
        raise ValueError("Invalid PDF header")
    sha = hashlib.sha256(pdf_bytes).hexdigest()
    src = conn.execute("SELECT id FROM Sources WHERE code = ?", (source_code,)).fetchone()
    if not src:
        raise ValueError("Unknown source_code")
    cur = conn.execute(
        """INSERT INTO Textbooks(curriculum_id, title_ar, edition_year, file_size_bytes, sha256, source_id, verification_level)
           VALUES (?, ?, ?, ?, ?, ?, 'SOURCE_ATTACHED')""",
        (curriculum_id, title_ar, edition_year, len(pdf_bytes), sha, src[0]),
    )
    conn.commit()
    return {"textbook_id": cur.lastrowid, "sha256": sha, "size_bytes": len(pdf_bytes)}


def register_question_image(conn: sqlite3.Connection, question_id: int, image_bytes: bytes, storage_dir: str, filename: str, role: str = "ORIGINAL_PAPER_SCAN") -> dict:
    w, h, fmt = inspect_image_bytes(image_bytes)
    sha = hashlib.sha256(image_bytes).hexdigest()
    os.makedirs(storage_dir, exist_ok=True)
    safe_name = os.path.basename(filename)
    dest = safe_resolve_inside(storage_dir, os.path.join(storage_dir, f"{sha[:12]}_{safe_name}"))
    with open(dest, "wb") as f:
        f.write(image_bytes)
    cur = conn.execute(
        "INSERT INTO QuestionImages(question_id, local_path, sha256, image_role, width, height) VALUES (?, ?, ?, ?, ?, ?)",
        (question_id, dest, sha, role, w, h),
    )
    conn.commit()
    return {"image_id": cur.lastrowid, "format": fmt, "width": w, "height": h, "sha256": sha, "local_path": dest}
