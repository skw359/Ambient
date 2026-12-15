"""Download chosen Commons candidates at 3840px.

Usage: python commons_fetch.py OUTDIR CANDIDATES_JSON:idx,idx ...
Writes OUTDIR/<slug>.jpg and OUTDIR/meta.json (license/attribution).
"""
import json, os, re, sys, urllib.request

UA = {"User-Agent": "AmbientLauncherAssetTool/1.0 (offline asset preparation)"}


def get(url):
    req = urllib.request.Request(url, headers=UA)
    with urllib.request.urlopen(req, timeout=120) as r:
        return r.read()


def main():
    outdir = sys.argv[1]
    os.makedirs(outdir, exist_ok=True)
    meta_path = os.path.join(outdir, "meta.json")
    meta = json.load(open(meta_path, encoding="utf-8")) if os.path.exists(meta_path) else {}
    for spec in sys.argv[2:]:
        path, idxs = spec.rsplit(":", 1)
        cands = json.load(open(path, encoding="utf-8"))
        for i in map(int, idxs.split(",")):
            c = cands[i]
            slug = re.sub(r"[^a-z0-9]+", "-", c["title"][5:].rsplit(".", 1)[0].lower()).strip("-")[:40]
            url = re.sub(r"/\d+px-", "/3840px-", c["thumb"])
            dest = os.path.join(outdir, slug + ".jpg")
            if not os.path.exists(dest):
                open(dest, "wb").write(get(url))
            meta[slug] = {k: c[k] for k in ("title", "license", "licenseUrl", "artist", "page")}
            print("ok", slug)
    json.dump(meta, open(meta_path, "w", encoding="utf-8"), indent=1, ensure_ascii=False)


if __name__ == "__main__":
    main()
