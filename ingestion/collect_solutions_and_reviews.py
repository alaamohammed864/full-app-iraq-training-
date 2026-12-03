#!/usr/bin/env python3
"""
Batch 2B & 3 Collector:
1. aselatna.com (All ministerial exam posts 2016-2025 via Blogger JSON feed)
2. iraqedu.net (Ministerial exams + Official Model Solutions cat=519, Chapter Solutions cat=380, Intensive Reviews cat=306,297)
3. mlizm.haltaelam.com (Summaries & Teacher Solutions / Mlazem across all 7 grades)
Strictly distinguishes official ministerial papers/solutions from teacher summaries & intensive reviews.
"""
import json
import os
import re
import ssl
import urllib.parse
import urllib.request
from datetime import datetime, timezone

CTX = ssl.create_default_context()
CTX.check_hostname = False
CTX.verify_mode = ssl.CERT_NONE
HEADERS = {"User-Agent": "IraqiEduResearchBot/1.0 (+educational-indexing)"}


def fetch_json(url: str, timeout: int = 15):
    req = urllib.request.Request(url, headers=HEADERS)
    with urllib.request.urlopen(req, timeout=timeout, context=CTX) as r:
        return json.loads(r.read().decode("utf-8", errors="ignore"))


def fetch_text(url: str, timeout: int = 12) -> str:
    req = urllib.request.Request(url, headers=HEADERS)
    with urllib.request.urlopen(req, timeout=timeout, context=CTX) as r:
        return r.read().decode("utf-8", errors="ignore")


def collect_aselatna() -> list[dict]:
    items = []
    start = 1
    while True:
        url = f"https://www.aselatna.com/feeds/posts/default?alt=json&max-results=150&start-index={start}"
        data = fetch_json(url)
        entries = data.get("feed", {}).get("entry", [])
        if not entries:
            break
        for e in entries:
            title = e.get("title", {}).get("$t", "").strip()
            cats = [c.get("term", "") for c in e.get("category", [])]
            content = e.get("content", {}).get("$t", "")
            imgs = list(dict.fromkeys(re.findall(r'https?://[^\s"\'<>]+\.(?:jpg|jpeg|png|webp)[^\s"\'<>]*', content, re.I)))
            alt_link = next((l["href"] for l in e.get("link", []) if l.get("rel") == "alternate"), None)
            year_m = re.search(r"(201[6-9]|202[0-6])", title + " " + " ".join(cats))
            items.append({
                "id": e.get("id", {}).get("$t", "").split("-")[-1],
                "title_ar": title,
                "labels": cats,
                "year": int(year_m.group(1)) if year_m else None,
                "source_url": alt_link,
                "image_urls": imgs,
                "image_count": len(imgs),
                "content_type": "ministerial_exam",
                "source_name": "أسئلتنا التعليمية (aselatna.com)",
                "source_classification": "مصدر تعليمي موثوق",
                "verification_status": "VERIFIED_SOURCE_PAGE" if imgs else "INCOMPLETE_NO_IMAGE",
            })
        if len(entries) < 150:
            break
        start += 150
    return items


def collect_iraqedu_category(cat_id: int, content_type: str, classification: str, max_pages: int = 8) -> list[dict]:
    items = []
    for page in range(1, max_pages + 1):
        url = f"https://iraqedu.net/wp-json/wp/v2/posts?categories={cat_id}&per_page=100&page={page}&_fields=id,date,link,title,categories"
        try:
            posts = fetch_json(url, timeout=15)
        except Exception:
            break
        if not posts:
            break
        for p in posts:
            title = re.sub(r"\s+", " ", p.get("title", {}).get("rendered", "")).strip()
            year_m = re.search(r"(201[6-9]|202[0-6])", title)
            has_solution_kw = any(k in title for k in ["اجوبة", "أجوبة", "حلول", "حل", "نموذجية"])
            items.append({
                "id": f"IQE-{p['id']}",
                "title_ar": title,
                "year": int(year_m.group(1)) if year_m else None,
                "has_official_solution_marker": has_solution_kw,
                "category_ids": p.get("categories", []),
                "source_url": p.get("link"),
                "published_at": p.get("date"),
                "content_type": content_type,
                "source_name": "المساعد التعليمي (iraqedu.net)",
                "source_classification": classification,
                "verification_status": "SOURCE_INDEXED_TELEGRAM_BOT_DL",
            })
        if len(posts) < 100:
            break
    return items


def collect_mlizm_haltaelam() -> list[dict]:
    grade_mlizm_pages = [
        ("G06_PRI", "السادس الابتدائي", "GENERAL", "https://m6pr.haltaelam.com/"),
        ("G01_INT", "الأول المتوسط", "GENERAL", "https://m1sc.haltaelam.com/"),
        ("G02_INT", "الثاني المتوسط", "GENERAL", "https://m2sc.haltaelam.com/"),
        ("G03_INT", "الثالث المتوسط", "GENERAL", "https://m3sc.haltaelam.com/"),
        ("G04_PRE", "الرابع الإعدادي", "SCIENTIFIC", "https://m4alm.haltaelam.com/"),
        ("G04_PRE", "الرابع الإعدادي", "LITERARY", "https://m4ad.haltaelam.com/"),
        ("G05_PRE", "الخامس الإعدادي", "SCIENTIFIC", "https://m5alm.haltaelam.com/"),
        ("G05_PRE", "الخامس الإعدادي", "LITERARY", "https://m5ad.haltaelam.com/"),
        ("G06_PRE", "السادس الإعدادي", "SCIENTIFIC", "https://m6alm.haltaelam.com/"),
        ("G06_PRE", "السادس الإعدادي", "LITERARY", "https://m6ad.haltaelam.com/"),
    ]
    results = []
    for gcode, gar, bcode, url in grade_mlizm_pages:
        try:
            html = fetch_text(url)
            links = re.findall(r'<a[^>]+href=["\'](https://[a-z0-9]+\.haltaelam\.com/?)["\'][^>]*>(.*?)</a>', html, re.I | re.S)
            seen = set()
            for href, inner in links:
                host = urllib.parse.urlparse(href).netloc.lower()
                if host in seen or any(skip in host for skip in ["mprim", "msec", "madid", "mlizm", "haltaelam.com", "m6pr", "m1sc", "m2sc", "m3sc", "m4", "m5", "m6"]):
                    if host == urllib.parse.urlparse(url).netloc.lower() or host.startswith(("mprim", "msec", "madid", "mlizm", "b", "qus", "haltaelam")):
                        continue
                if host in seen:
                    continue
                seen.add(host)
                label = re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", inner)).strip()
                results.append({
                    "grade_code": gcode,
                    "grade_ar": gar,
                    "branch_code": bcode,
                    "subject_label": label,
                    "source_url": href,
                    "content_type": "teacher_summary_mlzama",
                    "source_name": "طلاب العراق — الملازم والملخصات (mlizm.haltaelam.com)",
                    "source_classification": "مصدر غير رسمي يحتاج مراجعة",
                    "verification_status": "INDEXED_NEEDS_TEACHER_RIGHTS_REVIEW",
                })
        except Exception as e:
            print(f"mlizm err {url}: {e}")
    return results


def main():
    os.makedirs("data/catalog", exist_ok=True)
    now = datetime.now(timezone.utc).isoformat()

    print("Collecting aselatna.com ministerial archive...")
    aselatna = collect_aselatna()
    print(f"  aselatna entries: {len(aselatna)}")

    print("Collecting iraqedu.net ministerial + model solutions (cat=519)...")
    iqe_min = collect_iraqedu_category(519, "ministerial_exam_with_model_solution", "مصدر تعليمي موثوق", max_pages=14)
    print(f"  iraqedu cat=519 entries: {len(iqe_min)}")

    print("Collecting iraqedu.net chapter solutions (cat=380)...")
    iqe_chap = collect_iraqedu_category(380, "chapter_exercise_solution", "مصدر غير رسمي يحتاج مراجعة", max_pages=2)
    print(f"  iraqedu cat=380 entries: {len(iqe_chap)}")

    print("Collecting iraqedu.net intensive reviews (cat=306, 297)...")
    iqe_rev3 = collect_iraqedu_category(306, "review_or_candidates", "مصدر غير رسمي يحتاج مراجعة", max_pages=2)
    iqe_rev6 = collect_iraqedu_category(297, "review_or_candidates", "مصدر غير رسمي يحتاج مراجعة", max_pages=3)
    print(f"  iraqedu reviews entries: {len(iqe_rev3) + len(iqe_rev6)}")

    print("Collecting mlizm.haltaelam.com summaries...")
    mlizm = collect_mlizm_haltaelam()
    print(f"  mlizm entries: {len(mlizm)}")

    with open("data/catalog/aselatna_ministerial.json", "w", encoding="utf-8") as f:
        json.dump({"generated_at": now, "total_entries": len(aselatna), "items": aselatna}, f, ensure_ascii=False, indent=2)

    with open("data/catalog/iraqedu_solutions_and_reviews.json", "w", encoding="utf-8") as f:
        json.dump({
            "generated_at": now,
            "ministerial_with_solutions_count": len(iqe_min),
            "chapter_solutions_count": len(iqe_chap),
            "intensive_reviews_count": len(iqe_rev3) + len(iqe_rev6),
            "ministerial_with_solutions": iqe_min,
            "chapter_solutions": iqe_chap,
            "intensive_reviews": iqe_rev3 + iqe_rev6,
        }, f, ensure_ascii=False, indent=2)

    with open("data/catalog/mlizm_summaries_catalog.json", "w", encoding="utf-8") as f:
        json.dump({"generated_at": now, "total_entries": len(mlizm), "items": mlizm}, f, ensure_ascii=False, indent=2)


if __name__ == "__main__":
    main()
