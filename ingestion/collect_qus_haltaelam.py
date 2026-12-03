#!/usr/bin/env python3
"""
Batch 2A Collector: Iraqi Ministerial & School Exams from qus.haltaelam.com
Covers:
  - Ministerial: primary-6, middle-3, prep-6-sci (incl. bio/applied), prep-6-lit, tamhidi
  - Non-ministerial: final, midyear, monthly (for 1st/2nd Intermediate, 4th/5th Prep, etc.)
Respects robots.txt (Allow: /) and saves full structured metadata + downloads verified sample exam images.
"""
import hashlib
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

SECTIONS = [
    {"section": "ministerial_primary_6", "category": "ministerial_exam", "path": "ministerial/primary-6/"},
    {"section": "ministerial_middle_3", "category": "ministerial_exam", "path": "ministerial/middle-3/"},
    {"section": "ministerial_prep_6_sci", "category": "ministerial_exam", "path": "ministerial/prep-6-sci/"},
    {"section": "ministerial_prep_6_lit", "category": "ministerial_exam", "path": "ministerial/prep-6-lit/"},
    {"section": "tamhidi", "category": "ministerial_exam", "path": "tamhidi/"},
    {"section": "final", "category": "school_final_exam", "path": "final/"},
    {"section": "midyear", "category": "school_midyear_exam", "path": "midyear/"},
    {"section": "monthly", "category": "school_monthly_exam", "path": "monthly/"},
]


def fetch_text(url: str, timeout: int = 12) -> str:
    req = urllib.request.Request(url, headers=HEADERS)
    with urllib.request.urlopen(req, timeout=timeout, context=CTX) as r:
        return r.read().decode("utf-8", errors="ignore")


def collect_section_links(sec: dict) -> list[dict]:
    base = "https://qus.haltaelam.com/"
    first_url = base + sec["path"]
    html = fetch_text(first_url)
    pages = [int(p) for p in re.findall(r"\?page=(\d+)", html)]
    max_page = min(max(pages, default=1), 10)
    all_html = [html]
    for p in range(2, max_page + 1):
        try:
            all_html.append(fetch_text(f"{first_url}?page={p}"))
        except Exception:
            pass

    items = []
    seen = set()
    for page_html in all_html:
        # Match links to exam detail pages like /biology6s-min2026-d1/
        for slug in re.findall(r'href=["\'](/[a-z0-9-]+-(?:min|fin|mid|mon|tm)[a-z0-9-]*/)["\']', page_html, re.I):
            if slug in seen:
                continue
            seen.add(slug)
            items.append({
                "slug": slug.strip("/"),
                "url": "https://qus.haltaelam.com" + slug,
                "section": sec["section"],
                "category": sec["category"],
            })
    return items


def parse_exam_page(entry: dict) -> dict:
    url = entry["url"]
    try:
        html = fetch_text(url)
        title_m = re.search(r"<h1[^>]*>(.*?)</h1>", html, re.I | re.S)
        title = re.sub(r"<[^>]+>", " ", title_m.group(1)).strip() if title_m else entry["slug"]
        title = re.sub(r"\s+", " ", title)

        # Extract key-value metadata badges from page text
        plain = re.sub(r"<script.*?</script>|<style.*?</style>", " ", html, flags=re.S)
        plain = re.sub(r"<[^>]+>", "\n", plain)
        lines = [l.strip() for l in plain.splitlines() if l.strip()]

        meta = {}
        for idx, l in enumerate(lines[:-1]):
            if l in ("المرحلة", "الصف", "المادة", "النوع", "السنة", "الدور", "الشهر"):
                meta[l] = lines[idx + 1]

        # Extract actual exam paper images (excluding app icons/logos)
        imgs = []
        for img_url in re.findall(r'(?:src|data-src)=["\'](https?://[^"\']+\.(?:jpg|jpeg|png|webp)(?:\?[^"\']*)?)["\']', html, re.I):
            if any(skip in img_url.lower() for skip in ["app_image", "logo", "icon", "favicon", "avatar"]):
                continue
            if img_url not in imgs:
                imgs.append(img_url)

        year_m = re.search(r"(201[6-9]|202[0-6])", meta.get("السنة", "") + " " + title + " " + entry["slug"])
        year = int(year_m.group(1)) if year_m else None

        return {
            **entry,
            "title_ar": title,
            "stage_ar": meta.get("المرحلة"),
            "grade_ar": meta.get("الصف"),
            "subject_ar": meta.get("المادة"),
            "exam_type_ar": meta.get("النوع"),
            "year": year,
            "round_ar": meta.get("الدور") or meta.get("الشهر"),
            "image_urls": imgs,
            "image_count": len(imgs),
            "source_name": "طلاب العراق — أرشيف الأسئلة (qus.haltaelam.com)",
            "source_classification": "مصدر تعليمي موثوق",
            "verification_status": "VERIFIED_SOURCE_PAGE" if imgs else "INCOMPLETE_NO_IMAGE",
        }
    except Exception as e:
        return {**entry, "verification_status": "ERROR", "error": str(e), "image_urls": []}


def download_sample_images(records: list[dict], max_per_section: int = 4) -> None:
    os.makedirs("data/raw/exams", exist_ok=True)
    counts = {}
    seen_hashes = {}
    for r in records:
        sec = r["section"]
        if counts.get(sec, 0) >= max_per_section:
            continue
        imgs = r.get("image_urls") or []
        if not imgs:
            continue
        img_url = imgs[0]
        ext = os.path.splitext(urllib.parse.urlparse(img_url).path)[1] or ".jpg"
        if len(ext) > 5:
            ext = ".jpg"
        dest = f"data/raw/exams/{sec}/{r['slug']}{ext}"
        os.makedirs(os.path.dirname(dest), exist_ok=True)
        try:
            req = urllib.request.Request(img_url, headers={"User-Agent": "Mozilla/5.0"})
            with urllib.request.urlopen(req, timeout=12, context=CTX) as resp:
                data = resp.read()
            if len(data) > 5000:
                sha = hashlib.sha256(data).hexdigest()
                with open(dest, "wb") as f:
                    f.write(data)
                r["local_sample_image"] = dest
                r["sample_sha256"] = sha
                r["duplicate_image_of"] = seen_hashes.get(sha)
                if sha not in seen_hashes:
                    seen_hashes[sha] = r["slug"]
                counts[sec] = counts.get(sec, 0) + 1
        except Exception:
            pass


def main():
    os.makedirs("data/catalog", exist_ok=True)
    now = datetime.now(timezone.utc).isoformat()

    raw_entries = []
    seen_slugs = set()
    for sec in SECTIONS:
        print(f"Scanning qus section: {sec['path']}")
        try:
            found = collect_section_links(sec)
            added = 0
            for f_item in found:
                if f_item["slug"] not in seen_slugs:
                    seen_slugs.add(f_item["slug"])
                    raw_entries.append(f_item)
                    added += 1
            print(f"  Found {len(found)} links ({added} new unique)")
        except Exception as e:
            print(f"  ERROR scanning {sec['path']}: {e}")

    print(f"Parsing {len(raw_entries)} unique exam pages concurrently...")
    parsed = []
    with ThreadPoolExecutor(max_workers=12) as pool:
        futures = [pool.submit(parse_exam_page, e) for e in raw_entries]
        for fut in as_completed(futures):
            parsed.append(fut.result())

    parsed.sort(key=lambda x: (x.get("section", ""), str(x.get("year") or ""), x.get("slug", "")))
    download_sample_images(parsed, max_per_section=5)

    out_path = "data/catalog/qus_exams_catalog.json"
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump({"generated_at": now, "total_entries": len(parsed), "items": parsed}, f, ensure_ascii=False, indent=2)
    with_imgs = sum(1 for r in parsed if r.get("image_count", 0) > 0)
    print(f"Saved {len(parsed)} exams ({with_imgs} with verified images) -> {out_path}")


if __name__ == "__main__":
    main()
