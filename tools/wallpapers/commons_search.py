"""Search Wikimedia Commons for wide landscape photos and build a contact sheet.

Usage: python commons_search.py OUTDIR "query1" "query2" ...
"""
import json, os, sys, re, urllib.parse, urllib.request, io
from PIL import Image, ImageDraw

UA = {"User-Agent": "AmbientLauncherAssetTool/1.0 (offline asset preparation)"}
API = "https://commons.wikimedia.org/w/api.php"


def get(url):
    req = urllib.request.Request(url, headers=UA)
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.read()


def search(q, limit=50):
    params = {
        "action": "query", "format": "json",
        "prop": "imageinfo", "iiprop": "url|size|extmetadata|mime",
        "iiurlwidth": "480",
    }
    if q.startswith("cat:"):
        params.update({"generator": "categorymembers", "gcmtitle": "Category:" + q[4:],
                       "gcmtype": "file", "gcmlimit": str(limit), "gcmsort": "timestamp",
                       "gcmdir": "desc"})
    else:
        params.update({"generator": "search", "gsrsearch": q, "gsrnamespace": "6",
                       "gsrlimit": str(limit)})
    data = json.loads(get(API + "?" + urllib.parse.urlencode(params)))
    out = []
    for p in (data.get("query", {}).get("pages", {}) or {}).values():
        ii = p.get("imageinfo", [{}])[0]
        w, h = ii.get("width", 0), ii.get("height", 0)
        if ii.get("mime") != "image/jpeg" or w < 1920 or h == 0:
            continue
        ar = w / h
        if not (1.45 <= ar <= 1.9):
            continue
        md = ii.get("extmetadata", {})
        lic = md.get("LicenseShortName", {}).get("value", "")
        if not re.search(r"CC0|Public domain|CC BY(-SA)? [234]", lic, re.I):
            continue
        artist = re.sub("<[^>]+>", "", md.get("Artist", {}).get("value", "")).strip()
        out.append({
            "title": p["title"], "w": w, "h": h, "license": lic,
            "licenseUrl": md.get("LicenseUrl", {}).get("value", ""),
            "artist": artist, "url": ii["url"], "thumb": ii["thumburl"],
            "page": ii.get("descriptionurl", ""),
        })
    return out


def main():
    outdir = sys.argv[1]
    os.makedirs(outdir, exist_ok=True)
    seen, results = set(), []
    for q in sys.argv[2:]:
        for r in search(q):
            if r["title"] not in seen:
                seen.add(r["title"])
                results.append(r)
    with open(os.path.join(outdir, "candidates.json"), "w", encoding="utf-8") as f:
        json.dump(results, f, indent=1)
    # contact sheet
    tw, th, cols = 320, 190, 5
    rows = (len(results) + cols - 1) // cols
    sheet = Image.new("RGB", (cols * tw, rows * (th + 18)), "black")
    d = ImageDraw.Draw(sheet)
    for i, r in enumerate(results):
        try:
            im = Image.open(io.BytesIO(get(r["thumb"]))).convert("RGB")
        except Exception as e:  # noqa
            print("thumb fail", r["title"], e)
            continue
        im = im.resize((tw - 4, th - 4))
        x, y = (i % cols) * tw, (i // cols) * (th + 18)
        sheet.paste(im, (x + 2, y + 2))
        d.text((x + 4, y + th), f"{i}: {r['license'][:14]}", fill="white")
    sheet.save(os.path.join(outdir, "sheet.jpg"), quality=85)
    for i, r in enumerate(results):
        print(i, r["w"], r["h"], r["license"], "|", r["title"][5:80])


if __name__ == "__main__":
    main()
