#!/usr/bin/env python3
"""
PDF Text Extraction & Chapter Metadata Extractor (Batch 1B)
Uses Ghostscript (gs -sDEVICE=txtwrite) on locally downloaded Iraqi Ministry PDFs
and cross-references chapter/unit tables from yallandrs.net.
"""
import json
import os
import re
import ssl
import subprocess
import urllib.parse
import urllib.request
from datetime import datetime, timezone

CTX = ssl.create_default_context()
CTX.check_hostname = False
CTX.verify_mode = ssl.CERT_NONE
HEADERS = {"User-Agent": "IraqiEduResearchBot/1.0"}


def reverse_visual_rtl_line(line: str) -> str:
    """Ghostscript txtwrite outputs Arabic glyphs in visual left-to-right order per segment;
    keep raw and also produce a cleaned logical-order approximation for indexing."""
    s = re.sub(r"\s+", " ", line).strip()
    if not s:
        return ""
    # Check if line contains Arabic characters
    if re.search(r"[\u0600-\u06FF]", s):
        # Reverse character order if words appear visually mirrored, keeping ASCII numbers intact
        tokens = s.split(" ")
        # Reverse token order and Arabic char runs
        rev_tokens = []
        for tok in reversed(tokens):
            if re.search(r"[\u0600-\u06FF]", tok) and not re.search(r"[A-Za-z]", tok):
                rev_tokens.append(tok[::-1])
            else:
                rev_tokens.append(tok)
        return " ".join(rev_tokens)
    return s


def extract_pdf_pages_gs(pdf_path: str, first_page: int = 1, last_page: int = 6) -> list[str]:
    cmd = [
        "gs", "-q", "-dNOPAUSE", "-dBATCH",
        f"-dFirstPage={first_page}",
        f"-dLastPage={last_page}",
        "-sDEVICE=txtwrite",
        "-sOutputFile=-",
        pdf_path,
    ]
    proc = subprocess.run(cmd, capture_output=True, text=True, timeout=30)
    raw = proc.stdout or ""
    lines = [reverse_visual_rtl_line(l) for l in raw.splitlines()]
    return [l for l in lines if len(l) >= 2]


def count_pdf_pages_gs(pdf_path: str) -> int | None:
    cmd = [
        "gs", "-q", "-dNODISPLAY", "-dNOSAFER",
        "-c", f"({pdf_path}) (r) file runpdfbegin pdfpagecount = quit",
    ]
    try:
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=15)
        out = (proc.stdout or "").strip()
        return int(out) if out.isdigit() else None
    except Exception:
        return None


def main():
    os.makedirs("data/processed", exist_ok=True)
    with open("data/catalog/textbooks_catalog.json", "r", encoding="utf-8") as f:
        catalog = json.load(f)

    extractions = []
    for item in catalog["items"]:
        fv = item.get("file_verification") or {}
        local_path = fv.get("local_path")
        if not local_path or not os.path.exists(local_path):
            continue
        print(f"Extracting PDF metadata & TOC: {local_path}")
        page_count = count_pdf_pages_gs(local_path)
        front_lines = extract_pdf_pages_gs(local_path, 1, 6)
        joined = "\n".join(front_lines[:40])

        # Detect edition year & chapters/units keywords
        chapter_lines = [
            l for l in front_lines
            if any(k in l for k in ["الفصل", "الوحدة", "الباب", "الدرس", "المحتويات", "الفهرس"])
        ]
        extractions.append({
            "textbook_id": item["id"],
            "grade_code": item["grade_code"],
            "grade_ar": item["grade_ar"],
            "branch_code": item["branch_code"],
            "book_title_ar": item.get("book_title_ar"),
            "local_path": local_path,
            "sha256": fv.get("sha256"),
            "size_bytes": fv.get("size_bytes"),
            "page_count": page_count,
            "extracted_front_sample": joined[:1500],
            "detected_toc_lines": chapter_lines[:25],
            "extraction_method": "ghostscript_txtwrite_v1",
            "extracted_at": datetime.now(timezone.utc).isoformat(),
        })

    out_path = "data/processed/textbook_extractions.json"
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump({"total_extracted": len(extractions), "items": extractions}, f, ensure_ascii=False, indent=2)
    print(f"Extracted {len(extractions)} local PDFs -> {out_path}")


if __name__ == "__main__":
    main()
