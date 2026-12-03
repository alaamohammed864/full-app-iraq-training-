#!/usr/bin/env python3
"""
Batch 1C Collector: Extract real textbook unit/chapter structure & page counts
from yallandrs.net (robots.txt Allow: /) across all 7 target grades.
"""
import json
import os
import re
import ssl
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone

CTX = ssl.create_default_context()
CTX.check_hostname = False
CTX.verify_mode = ssl.CERT_NONE
HEADERS = {"User-Agent": "IraqiEduResearchBot/1.0 (+educational-indexing)"}

GRADE_BOOK_HUBS = [
    ("G06_PRI", "السادس الابتدائي", "GENERAL", "جميع-كتب-السادس-الابتدائي-pdf/"),
    ("G01_INT", "الأول المتوسط", "GENERAL", "جميع-كتب-الصف-الاول-المتوسط/"),
    ("G02_INT", "الثاني المتوسط", "GENERAL", "جميع-كتب-الصف-الثاني-متوسط/"),
    ("G03_INT", "الثالث المتوسط", "GENERAL", "جميع-كتب-الصف-الثالث-متوسط/"),
    ("G04_PRE", "الرابع الإعدادي", "SCIENTIFIC", "جميع-كتب-الصف-الرابع-العلمي/"),
    ("G04_PRE", "الرابع الإعدادي", "LITERARY", "جميع-كتب-الصف-الرابع-الادبي/"),
    ("G05_PRE", "الخامس الإعدادي", "SCIENTIFIC", "جميع-كتب-الصف-الخامس-العلمي/"),
    ("G05_PRE", "الخامس الإعدادي", "LITERARY", "جميع-كتب-الصف-الخامس-الادبي/"),
    ("G06_PRE", "السادس الإعدادي", "BIOLOGICAL", "جميع-كتب-الصف-السادس-الاحيائي/"),
    ("G06_PRE", "السادس الإعدادي", "LITERARY", "جميع-كتب-الصف-السادس-الادبي/"),
]


def fetch_text(url: str) -> str:
    req = urllib.request.Request(url, headers=HEADERS)
    with urllib.request.urlopen(req, timeout=15, context=CTX) as r:
        return r.read().decode("utf-8", errors="ignore")


def parse_book_metadata(task: tuple) -> dict:
    gcode, gar, bcode, path = task
    url = "https://yallandrs.net/" + urllib.parse.quote(path)
    try:
        html = fetch_text(url)
        title_m = re.search(r"<h1[^>]*>(.*?)</h1>", html, re.I | re.S)
        title = re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", title_m.group(1))).strip() if title_m else path

        pages_m = re.search(r'"numberOfPages"\s*:\s*(\d+)', html)
        num_pages = int(pages_m.group(1)) if pages_m else None

        # Extract chapters/units from list items or headings
        plain = re.sub(r"<script.*?</script>|<style.*?</style>", " ", html, flags=re.S)
        plain = re.sub(r"<[^>]+>", "\n", plain)
        lines = [re.sub(r"\s+", " ", l).strip() for l in plain.splitlines()]
        chapters = [
            l for l in lines
            if 6 <= len(l) <= 120 and re.match(r"^(?:الفصل|الوحدة|الباب|الدرس|Unit)\b", l, re.I)
        ]
        chapters = list(dict.fromkeys(chapters))

        return {
            "grade_code": gcode,
            "grade_ar": gar,
            "branch_code": bcode,
            "title_ar": title,
            "number_of_pages": num_pages,
            "chapters_extracted": chapters[:30],
            "source_url": url,
            "source_name": "يلا ندرس (yallandrs.net)",
            "source_classification": "مصدر تعليمي موثوق",
        }
    except Exception as e:
        return {"grade_code": gcode, "branch_code": bcode, "source_url": url, "error": str(e)}


def main():
    os.makedirs("data/processed", exist_ok=True)
    now = datetime.now(timezone.utc).isoformat()

    book_tasks = []
    for gcode, gar, bcode, hub_path in GRADE_BOOK_HUBS:
        hub_url = "https://yallandrs.net/" + urllib.parse.quote(hub_path)
        try:
            html = fetch_text(hub_url)
            subpaths = []
            for href in re.findall(r'href=["\'](/[^"\']+-pdf/)["\']', html, re.I):
                decoded = urllib.parse.unquote(href).lstrip("/")
                if decoded.startswith("جميع-كتب-"):
                    continue
                if decoded not in subpaths:
                    subpaths.append(decoded)
            print(f"{gar} ({bcode}): found {len(subpaths)} book pages on yallandrs")
            for sp in subpaths:
                book_tasks.append((gcode, gar, bcode, sp))
        except Exception as e:
            print(f"Hub err {hub_url}: {e}")

    results = []
    with ThreadPoolExecutor(max_workers=10) as pool:
        for fut in as_completed([pool.submit(parse_book_metadata, t) for t in book_tasks]):
            results.append(fut.result())

    results.sort(key=lambda x: (x.get("grade_code", ""), x.get("branch_code", ""), x.get("title_ar", "")))
    out_path = "data/processed/yallandrs_curriculum_units.json"
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump({"generated_at": now, "total_books": len(results), "items": results}, f, ensure_ascii=False, indent=2)
    print(f"Saved {len(results)} book metadata/unit records -> {out_path}")


if __name__ == "__main__":
    main()
