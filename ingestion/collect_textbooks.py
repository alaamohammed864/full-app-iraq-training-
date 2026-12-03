#!/usr/bin/env python3
"""
Batch 1 Collector: Official Iraqi Curriculum Textbooks (Grades 6 Primary -> 6 Preparatory)
Concurrent, resumable, and fast. Downloads 1 verified sample PDF per grade/branch locally
and verifies PDF headers + declared sizes for all remaining official textbooks.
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

GRADE_PAGES = [
    {"grade_code": "G06_PRI", "grade_ar": "السادس الابتدائي", "branch_code": "GENERAL", "branch_ar": "عام", "url": "https://b6pr.haltaelam.com/"},
    {"grade_code": "G01_INT", "grade_ar": "الأول المتوسط", "branch_code": "GENERAL", "branch_ar": "عام", "url": "https://b1sc.haltaelam.com/"},
    {"grade_code": "G02_INT", "grade_ar": "الثاني المتوسط", "branch_code": "GENERAL", "branch_ar": "عام", "url": "https://b2sc.haltaelam.com/"},
    {"grade_code": "G03_INT", "grade_ar": "الثالث المتوسط", "branch_code": "GENERAL", "branch_ar": "عام", "url": "https://b3sc.haltaelam.com/"},
    {"grade_code": "G04_PRE", "grade_ar": "الرابع الإعدادي", "branch_code": "SCIENTIFIC", "branch_ar": "علمي", "url": "https://b4alm.haltaelam.com/"},
    {"grade_code": "G04_PRE", "grade_ar": "الرابع الإعدادي", "branch_code": "LITERARY", "branch_ar": "أدبي", "url": "https://b4ad.haltaelam.com/"},
    {"grade_code": "G05_PRE", "grade_ar": "الخامس الإعدادي", "branch_code": "SCIENTIFIC", "branch_ar": "علمي", "url": "https://b5alm.haltaelam.com/"},
    {"grade_code": "G05_PRE", "grade_ar": "الخامس الإعدادي", "branch_code": "LITERARY", "branch_ar": "أدبي", "url": "https://b5ad.haltaelam.com/"},
    {"grade_code": "G06_PRE", "grade_ar": "السادس الإعدادي", "branch_code": "SCIENTIFIC", "branch_ar": "علمي", "url": "https://b6alm.haltaelam.com/"},
    {"grade_code": "G06_PRE", "grade_ar": "السادس الإعدادي", "branch_code": "LITERARY", "branch_ar": "أدبي", "url": "https://b6ad.haltaelam.com/"},
]

IGNORED_SUBDOMAINS = {
    "haltaelam.com", "book.haltaelam.com", "bprim.haltaelam.com", "bsec.haltaelam.com",
    "badid.haltaelam.com", "b1pr.haltaelam.com", "b2pr.haltaelam.com", "b3pr.haltaelam.com",
    "b4pr.haltaelam.com", "b5pr.haltaelam.com", "b6pr.haltaelam.com",
    "b1sc.haltaelam.com", "b2sc.haltaelam.com", "b3sc.haltaelam.com",
    "b4ad.haltaelam.com", "b4alm.haltaelam.com", "b5ad.haltaelam.com",
    "b5alm.haltaelam.com", "b6ad.haltaelam.com", "b6alm.haltaelam.com",
    "mlizm.haltaelam.com", "qus.haltaelam.com", "results.haltaelam.com",
    "timers.haltaelam.com", "news.haltaelam.com", "vid.haltaelam.com",
    "www.haltaelam.com",
}


def fetch_text(url: str, timeout: int = 10) -> str:
    req = urllib.request.Request(url, headers=HEADERS)
    with urllib.request.urlopen(req, timeout=timeout, context=CTX) as resp:
        return resp.read().decode("utf-8", errors="ignore")


def extract_subject_subdomains(html: str) -> list[dict]:
    anchors = re.findall(r'<a[^>]+href=["\'](https://[a-z0-9]+\.haltaelam\.com/?)["\'][^>]*>(.*?)</a>', html, re.I | re.S)
    results = []
    seen = set()
    for href, inner in anchors:
        host = urllib.parse.urlparse(href).netloc.lower()
        if host in IGNORED_SUBDOMAINS or host in seen:
            continue
        seen.add(host)
        clean_title = re.sub(r"<[^>]+>", " ", inner)
        clean_title = re.sub(r"\s+", " ", clean_title).strip()
        results.append({"url": href.rstrip("/") + "/", "host": host, "anchor_label": clean_title})
    return results


def parse_book_page(url: str) -> dict:
    html = fetch_text(url)
    title_match = re.search(r"<title>(.*?)</title>", html, re.I | re.S)
    page_title = re.sub(r"\s+", " ", title_match.group(1)).strip() if title_match else ""
    h1_match = re.search(r"<h1[^>]*>(.*?)</h1>", html, re.I | re.S)
    h1_text = re.sub(r"<[^>]+>", " ", h1_match.group(1)).strip() if h1_match else page_title

    drive_links = re.findall(r"https://drive\.google\.com/file/d/([a-zA-Z0-9_-]+)", html)
    direct_pdfs = re.findall(r'https?://[^\s"\'<>]+\.pdf(?:\?[^\s"\'<>]*)?', html, re.I)

    year_match = re.search(r"(202[0-9]|201[6-9])", page_title + " " + html[:3000])
    edition_year = int(year_match.group(1)) if year_match else None

    drive_id = drive_links[0] if drive_links else None
    download_url = f"https://drive.google.com/uc?export=download&id={drive_id}" if drive_id else (direct_pdfs[0] if direct_pdfs else None)

    return {
        "page_title": page_title,
        "book_title_ar": re.sub(r"\s+", " ", h1_text).strip(),
        "edition_year": edition_year,
        "drive_file_id": drive_id,
        "source_view_url": f"https://drive.google.com/file/d/{drive_id}/view?usp=sharing" if drive_id else None,
        "download_url": download_url,
    }


def sha256_file(path: str) -> tuple[str, int, bool]:
    h = hashlib.sha256()
    total = 0
    is_pdf = False
    with open(path, "rb") as f:
        first = f.read(65536)
        if first:
            is_pdf = first.startswith(b"%PDF")
            h.update(first)
            total += len(first)
        while True:
            chunk = f.read(65536)
            if not chunk:
                break
            h.update(chunk)
            total += len(chunk)
    return h.hexdigest(), total, is_pdf


def verify_pdf(url: str, dest_path: str, download_if_missing: bool = False) -> dict:
    if os.path.exists(dest_path) and os.path.getsize(dest_path) > 1024:
        digest, size, is_pdf = sha256_file(dest_path)
        return {
            "reachable": True,
            "is_pdf": is_pdf,
            "size_bytes": size,
            "local_path": dest_path,
            "sha256": digest,
        }
    req_headers = {"User-Agent": "Mozilla/5.0"}
    if not download_if_missing:
        req_headers["Range"] = "bytes=0-1023"
    req = urllib.request.Request(url, headers=req_headers)
    try:
        with urllib.request.urlopen(req, timeout=20, context=CTX) as resp:
            content_type = resp.headers.get("Content-Type", "")
            content_range = resp.headers.get("Content-Range", "")
            content_len = resp.headers.get("Content-Length")
            total_declared = None
            if "/" in content_range:
                tail = content_range.split("/")[-1]
                if tail.isdigit():
                    total_declared = int(tail)
            elif content_len and content_len.isdigit():
                total_declared = int(content_len)

            first_bytes = resp.read(1024)
            is_pdf = first_bytes.startswith(b"%PDF")
            if is_pdf and download_if_missing and (total_declared is None or total_declared <= 25_000_000):
                os.makedirs(os.path.dirname(dest_path), exist_ok=True)
                hasher = hashlib.sha256()
                hasher.update(first_bytes)
                total = len(first_bytes)
                with open(dest_path, "wb") as f:
                    f.write(first_bytes)
                    while True:
                        chunk = resp.read(65536)
                        if not chunk:
                            break
                        f.write(chunk)
                        hasher.update(chunk)
                        total += len(chunk)
                return {
                    "reachable": True,
                    "is_pdf": True,
                    "content_type": content_type,
                    "size_bytes": total,
                    "local_path": dest_path,
                    "sha256": hasher.hexdigest(),
                }
            return {
                "reachable": True,
                "is_pdf": is_pdf,
                "content_type": content_type,
                "declared_bytes": total_declared,
                "local_path": None,
                "sha256": None,
            }
    except Exception as e:
        return {"reachable": False, "is_pdf": False, "error": str(e)}


def process_one(task: dict) -> dict:
    gp = task["gp"]
    subj = task["subj"]
    idx = task["idx"]
    now = task["now"]
    try:
        info = parse_book_page(subj["url"])
        did = info.get("drive_file_id")
        safe_host = subj["host"].split(".")[0]
        dest = f"data/raw/textbooks/{gp['grade_code']}/{safe_host}.pdf"
        already_local = os.path.exists(dest) and os.path.getsize(dest) > 1024
        check = (
            verify_pdf(info["download_url"], dest, download_if_missing=(already_local or task["download_sample"]))
            if info.get("download_url")
            else {"reachable": False, "is_pdf": False, "error": "No download URL"}
        )
        return {
            "id": f"TB-{gp['grade_code']}-{gp['branch_code']}-{idx+1:02d}",
            "grade_code": gp["grade_code"],
            "grade_ar": gp["grade_ar"],
            "branch_code": gp["branch_code"],
            "branch_ar": gp["branch_ar"],
            "subject_label": subj["anchor_label"] or info["book_title_ar"],
            "book_title_ar": info["book_title_ar"],
            "edition_year": info["edition_year"],
            "source_name": "طلاب العراق / المناهج الرسمية لوزارة التربية العراقية (haltaelam.com)",
            "source_classification": "مصدر تعليمي موثوق",
            "source_page_url": subj["url"],
            "source_drive_url": info["source_view_url"],
            "download_url": info["download_url"],
            "drive_file_id": did,
            "verification_status": "VERIFIED_PDF" if check.get("is_pdf") else "NEEDS_REVIEW",
            "file_verification": check,
            "collected_at": now,
            "usage_rights": "نسخة وزارة التربية العراقية المنشورة للطلبة مجاناً — للإسناد المرجعي",
        }
    except Exception as e:
        return {
            "id": f"TB-{gp['grade_code']}-{gp['branch_code']}-{idx+1:02d}",
            "grade_code": gp["grade_code"],
            "grade_ar": gp["grade_ar"],
            "branch_code": gp["branch_code"],
            "branch_ar": gp["branch_ar"],
            "subject_label": subj["anchor_label"],
            "source_page_url": subj["url"],
            "verification_status": "ERROR",
            "error": str(e),
            "collected_at": now,
        }


def main():
    os.makedirs("data/catalog", exist_ok=True)
    os.makedirs("data/raw/textbooks", exist_ok=True)
    now = datetime.now(timezone.utc).isoformat()

    tasks = []
    for gp in GRADE_PAGES:
        print(f"Scanning {gp['grade_ar']} ({gp['branch_ar']}): {gp['url']}")
        try:
            index_html = fetch_text(gp["url"])
            subjects = extract_subject_subdomains(index_html)
            print(f"  Found {len(subjects)} textbook links")
            for idx, subj in enumerate(subjects):
                tasks.append({
                    "gp": gp,
                    "subj": subj,
                    "idx": idx,
                    "now": now,
                    "download_sample": (idx == 0),  # 1 full local PDF per grade+branch
                })
        except Exception as e:
            print(f"  ERROR scanning {gp['url']}: {e}")

    collected = []
    with ThreadPoolExecutor(max_workers=8) as pool:
        futures = [pool.submit(process_one, t) for t in tasks]
        for fut in as_completed(futures):
            collected.append(fut.result())

    collected.sort(key=lambda r: r["id"])
    # Duplicate detection by drive_file_id
    seen_ids = {}
    for r in collected:
        did = r.get("drive_file_id")
        if did:
            if did in seen_ids:
                r["duplicate_of"] = seen_ids[did]
            else:
                seen_ids[did] = r["id"]
                r["duplicate_of"] = None

    out_path = "data/catalog/textbooks_catalog.json"
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump({"generated_at": now, "total_entries": len(collected), "items": collected}, f, ensure_ascii=False, indent=2)
    verified = sum(1 for r in collected if r.get("verification_status") == "VERIFIED_PDF")
    local_count = sum(1 for r in collected if (r.get("file_verification") or {}).get("local_path"))
    print(f"Saved {len(collected)} textbooks ({verified} verified PDF, {local_count} downloaded locally) -> {out_path}")


if __name__ == "__main__":
    main()
