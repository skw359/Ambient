"""Prepare bundled Ambient wallpapers: crop to 16:9, resize, and compute depth masks.

The depth mask marks the *foreground* (mountains, trees, buildings) that should be drawn in
front of the clock. Masks are computed with a skyline search (dynamic programming over a
colour-gradient cost image), restricted to a per-image vertical band, then refined at full
resolution and feathered. The app uses a simplified Kotlin port of this approach for
user-imported wallpapers (`wallpaper/SkylineMaskGenerator.kt`, without the full-resolution refinement).

Usage:
    python prepare_wallpapers.py SOURCE_DIR OUT_ASSETS_DIR [PREVIEW_DIR] [CLOCK_FONT]

Requires: numpy, pillow, scipy.
"""
import json
import os
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont
from scipy import ndimage

OUT_W, OUT_H = 1920, 1080
WORK_W = 480

# Clock box used for previews (fractions of the frame) - mirrors ClockLayout in ui/home/DepthClock.kt.
CLOCK_TOP, CLOCK_BOTTOM = 0.165, 0.46

# id -> source file, crop centre (fx, fy), zoom (>=1), skyline band (top, bottom) as
# fractions of the *output* frame, metadata.
# Where the automatic search fails (snow or mist against a pale sky), hand-traced points in output
# pixels correct it: `outline` replaces the skyline, `fill` adds foreground polygons, and `fade`
# (fractions of the height) dissolves the mask between two rows.
SPECS = [
    dict(id="kirkjufell-day", src="kirkjufell-mountain-unsplash.jpg", crop=(0.5, 0.42, 1.0),
         band=(0.18, 0.60), title="Kirkjufell", location="Snæfellsnes, Iceland", tod=["day"]),
    dict(id="kirkjufell-dusk", src="kirkjufell-panoramio-2.jpg", crop=(0.5, 0.5, 1.0),
         band=(0.25, 0.70), title="Kirkjufell at dusk", location="Snæfellsnes, Iceland",
         tod=["dusk"]),
    dict(id="kirkjufell-blue", src="kirkjufell-reflection-16443750216.jpg", crop=(0.42, 0.5, 1.0),
         band=(0.15, 0.65), title="Kirkjufell, blue hour", location="Snæfellsnes, Iceland",
         tod=["night", "dawn"]),
    dict(id="teide", src="teide-von-nordosten-zuschnitt-1.jpg", crop=(0.5, 0.5, 1.0),
         band=(0.20, 0.75), title="Teide", location="Tenerife, Spain", tod=["day"]),
    dict(id="cap-de-long", src="lac-de-cap-de-long-22.jpg", crop=(0.5, 0.45, 1.0),
         band=(0.21, 0.62), title="Lac de Cap de Long", location="Pyrenees, France",
         tod=["day"]),
    dict(id="jokulsarlon", src="jokulsarlon-lake-iceland.jpg", crop=(0.5, 0.38, 1.0),
         band=(0.25, 0.62), title="Jökulsárlón", location="Iceland", tod=["dusk", "dawn"]),
    dict(id="mayon", src="the-majesty.jpg", crop=(0.5, 0.5, 1.0),
         band=None, title="Mayon at first light", location="Albay, Philippines",
         tod=["dawn", "dusk"]),
    dict(id="schenna-dusk", src="schenna-it-abendd-mmerung-2026-4135.jpg", crop=(0.5, 0.62, 1.0),
         band=(0.45, 0.98), title="Evening over Schenna", location="South Tyrol, Italy",
         tod=["night", "dusk"]),
    dict(id="matterhorn-sunset", src="matterhorn-sunset-2016-unsplash.jpg", crop=(0.5, 0.5, 1.0),
         band=(0.20, 0.82), title="Matterhorn at sunset", location="Zermatt, Switzerland", tod=["dusk"],
         fill=[[(786, 311), (807, 317), (840, 353), (873, 393), (893, 432), (920, 462), (945, 510),
                (960, 547), (1000, 593), (1053, 643), (1103, 673), (1140, 697), (1140, 760),
                (780, 760), (780, 330)]]),
    dict(id="matterhorn-twilight", src="matterhorn-and-stellisee-in-twilight.jpg", crop=(1.0, 0.0, 1.2),
         band=(0.08, 0.55), title="Stellisee in twilight", location="Zermatt, Switzerland", tod=["dusk", "night"]),
    dict(id="fuji-sunset", src="mount-fuji-at-sunset-march-2025.jpg", crop=(0.46, 0.545, 1.15),
         band=(0.30, 0.82), title="Mount Fuji at sunset", location="Lake Kawaguchi, Japan", tod=["dusk", "dawn"],
         fill=[[(760, 531), (855, 497), (960, 450), (1020, 418), (1060, 395), (1100, 391),
                (1114, 386), (1140, 397), (1210, 437), (1280, 479), (1355, 510), (1405, 523),
                (1480, 535), (1480, 609), (760, 609)]]),
    dict(id="hoverla-dusk", src="lone-peak.jpg", crop=(0.505, 1.0, 1.3),
         band=(0.30, 0.64), title="Hoverla after sunset", location="Carpathians, Ukraine", tod=["dusk", "dawn"],
         fade=(0.49, 0.56)),
    dict(id="everest-dusk", src="sunset-view-of-everest.jpg", crop=(0.5, 0.5, 1.0),
         band=(0.34, 0.72), title="Everest at sunset", location="Khumbu, Nepal", tod=["dusk", "night"],
         outline=[(0, 572), (35, 552), (70, 555), (100, 546), (125, 547), (178, 580), (185, 587),
                  (200, 584), (220, 590), (238, 599), (290, 580), (320, 565), (375, 541),
                  (415, 552), (455, 585), (485, 595), (505, 612), (540, 617), (600, 585),
                  (675, 545), (745, 506), (762, 510), (800, 491), (820, 472), (838, 460),
                  (870, 472), (900, 495), (935, 532), (960, 546), (990, 536), (1017, 522),
                  (1055, 506), (1068, 507), (1092, 462), (1125, 440), (1180, 399), (1205, 422),
                  (1252, 491), (1300, 502), (1305, 519), (1350, 527), (1395, 521), (1435, 534),
                  (1455, 531), (1495, 544), (1542, 552), (1595, 587), (1635, 610), (1700, 610),
                  (1710, 601), (1740, 597), (1780, 601), (1812, 589), (1850, 599), (1885, 622),
                  (1920, 640)]),
    dict(id="vang-vieng-sunset", src="wooden-walkway-leading-to-a-hut-with-str.jpg", crop=(0.5, 0.0, 1.0),
         band=(0.10, 0.65), title="Sunset in Vang Vieng", location="Laos", tod=["dusk"]),
]


def crop_16x9(im, fx, fy, zoom):
    w, h = im.size
    target = OUT_W / OUT_H
    if w / h > target:
        ch = h / zoom
        cw = ch * target
    else:
        cw = w / zoom
        ch = cw / target
    cx = min(max(fx * w, cw / 2), w - cw / 2)
    cy = min(max(fy * h, ch / 2), h - ch / 2)
    box = (cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2)
    return im.crop(tuple(int(round(v)) for v in box)).resize((OUT_W, OUT_H), Image.LANCZOS)


def gradient_cost(rgb):
    """Vertical colour-gradient magnitude, favouring bright-above / dark-below transitions."""
    f = rgb.astype(np.float32) / 255.0
    f = ndimage.gaussian_filter(f, sigma=(1.0, 1.0, 0))
    lum = f @ np.array([0.299, 0.587, 0.114], np.float32)
    # Opponent channels emphasise blue sky vs warm/green ground.
    by = f[..., 2] - (f[..., 0] + f[..., 1]) / 2
    dy = lambda a: np.pad(a[2:] - a[:-2], ((1, 1), (0, 0)))  # noqa: E731
    g = np.abs(dy(lum)) * 1.0 + np.abs(dy(by)) * 0.8
    gx = np.abs(np.pad(lum[:, 2:] - lum[:, :-2], ((0, 0), (1, 1))))
    g = g + 0.35 * gx
    return g / (g.max() + 1e-6)


def skyline_dp(cost, band, max_step, smooth):
    """Find y(x) minimising sum(cost) + smooth*|dy|; returns array of y per column."""
    h, w = cost.shape
    top, bottom = band
    inf = 1e9
    c = cost.copy()
    c[:top] = inf
    c[bottom:] = inf
    acc = c[:, 0].copy()
    back = np.zeros((h, w), np.int32)
    ys = np.arange(h)
    for x in range(1, w):
        best = np.full(h, inf)
        arg = np.zeros(h, np.int32)
        for d in range(-max_step, max_step + 1):
            shifted = np.full(h, inf)
            if d >= 0:
                shifted[d:] = acc[: h - d] if d else acc
            else:
                shifted[:d] = acc[-d:]
            cand = shifted + smooth * abs(d)
            better = cand < best
            best[better] = cand[better]
            arg[better] = (ys - d)[better]
        acc = best + c[:, x]
        back[:, x] = arg
    y = np.zeros(w, np.int32)
    y[-1] = int(np.argmin(acc))
    for x in range(w - 1, 0, -1):
        y[x - 1] = back[y[x], x]
    return y


def opponent(rgb):
    f = rgb.astype(np.float32) / 255.0
    lum = f @ np.array([0.299, 0.587, 0.114], np.float32)
    # Chroma is weighted above luminance: snow and pale sky differ mostly in hue.
    return np.stack([lum, 2.5 * (f[..., 0] - f[..., 1]),
                     2.5 * ((f[..., 0] + f[..., 1]) / 2 - f[..., 2])], -1)


def sky_probability(small, band_px):
    """Soft per-pixel probability of being sky, from colour models sampled above the band
    (assumed sky) and below it (assumed ground)."""
    from scipy.cluster.vq import kmeans2
    feat = opponent(ndimage.uniform_filter(small.astype(np.float32), size=(3, 3, 1)))
    top, bottom = band_px
    rng = np.random.default_rng(7)

    def model(samples):
        samples = samples.reshape(-1, 3)
        if len(samples) > 4000:
            samples = samples[rng.choice(len(samples), 4000, replace=False)]
        cents, _ = kmeans2(samples, 10, seed=7, minit="++")
        return cents

    sky = model(feat[: max(top, 2)])
    ground = model(feat[min(bottom, feat.shape[0] - 2):])

    def dist(cents):
        d = ((feat[..., None, :] - cents[None, None]) ** 2).sum(-1)
        return d.min(-1)

    ds, dg = dist(sky), dist(ground)
    return dg / (ds + dg + 1e-6)


def compute_mask(img, band):
    w, h = img.size
    scale = WORK_W / w
    small = np.asarray(img.resize((WORK_W, int(h * scale)), Image.BILINEAR))
    sh = small.shape[0]
    band_px = (int(band[0] * sh), int(band[1] * sh))
    p = sky_probability(small, band_px)
    # Region cost of placing the skyline at row y: non-sky above + sky below.
    above = np.vstack([np.zeros((1, p.shape[1])), np.cumsum(1 - p, 0)[:-1]])
    below = np.cumsum(p[::-1], 0)[::-1]
    region = (above + below) / sh
    cost = -gradient_cost(small) + 1.6 * region
    ys = skyline_dp(cost, band_px, max_step=6, smooth=0.03)

    # Refine at full resolution within a narrow band around the up-scaled path.
    full = np.asarray(img)
    gcost = -gradient_cost(full)
    up = np.interp(np.arange(w) * scale, np.arange(WORK_W), ys) / scale
    up = up.astype(np.int32)
    rad = 12
    yy = np.arange(h)[:, None]
    allowed = np.abs(yy - up[None, :]) <= rad
    gcost = np.where(allowed, gcost, 1e9)
    yf = skyline_dp(gcost, (0, h), max_step=8, smooth=0.015)

    # Anti-aliased foreground mask: 1 below the skyline, 0 above.
    dist = yy - yf[None, :].astype(np.float32)
    mask = np.clip(dist + 0.5, 0.0, 1.0)
    mask = ndimage.gaussian_filter(mask, sigma=1.1)
    return (mask * 255).astype(np.uint8), yf


def outline_mask(points):
    """Foreground below a hand-traced skyline."""
    xs, ys = zip(*points)
    line = np.interp(np.arange(OUT_W), xs, ys).astype(np.float32)
    mask = np.clip(np.arange(OUT_H)[:, None] - line[None, :] + 0.5, 0.0, 1.0)
    return (ndimage.gaussian_filter(mask, sigma=1.1) * 255).astype(np.uint8)


def correct_mask(mask, fill=(), fade=None):
    """Apply a spec's hand corrections to a mask."""
    for polygon in fill:
        layer = Image.new("L", (OUT_W * 4, OUT_H * 4), 0)
        ImageDraw.Draw(layer).polygon([(x * 4, y * 4) for x, y in polygon], fill=255)
        layer = np.asarray(layer.resize((OUT_W, OUT_H), Image.BOX), np.float32)
        mask = np.maximum(mask, ndimage.gaussian_filter(layer, sigma=1.1).astype(np.uint8))
    if fade:
        top, bottom = fade[0] * OUT_H, fade[1] * OUT_H
        alpha = np.clip((bottom - np.arange(OUT_H)) / (bottom - top), 0.0, 1.0)[:, None]
        mask = (mask * alpha).astype(np.uint8)
    return mask


def preview(img, mask, font_path, out_path):
    base = img.convert("RGBA")
    w, h = base.size
    clock = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    if font_path:
        cap = (CLOCK_BOTTOM - CLOCK_TOP) * h
        font = ImageFont.truetype(font_path, int(cap / 0.79))
        d = ImageDraw.Draw(clock)
        text = "4:48"
        bbox = d.textbbox((0, 0), text, font=font)
        tx = (w - (bbox[2] - bbox[0])) / 2 - bbox[0]
        ty = CLOCK_TOP * h - bbox[1]
        d.text((tx, ty), text, font=font, fill=(255, 255, 255, 255))
        grad = np.linspace(0, 1, h)[:, None]
        t = np.clip((grad - CLOCK_TOP) / (CLOCK_BOTTOM - CLOCK_TOP), 0, 1)
        alpha_scale = 0.95 - 0.65 * t
        a = np.asarray(clock)[..., 3].astype(np.float32) * alpha_scale
        a = a * (1 - np.asarray(mask, np.float32) / 255.0)
        arr = np.asarray(clock).copy()
        arr[..., 3] = a.astype(np.uint8)
        clock = Image.fromarray(arr, "RGBA")
    out = Image.alpha_composite(base, clock).convert("RGB")
    out.resize((960, 540), Image.LANCZOS).save(out_path, quality=88)


def main():
    src_dir, out_dir = sys.argv[1], sys.argv[2]
    prev_dir = sys.argv[3] if len(sys.argv) > 3 else None
    font_path = sys.argv[4] if len(sys.argv) > 4 else None
    only = set(os.environ.get("ONLY", "").split(",")) - {""}
    os.makedirs(out_dir, exist_ok=True)
    if prev_dir:
        os.makedirs(prev_dir, exist_ok=True)
    meta = json.load(open(os.path.join(src_dir, "meta.json"), encoding="utf-8"))
    catalog = []
    for spec in SPECS:
        src_slug = spec["src"].rsplit(".", 1)[0]
        m = meta[src_slug]
        catalog.append({
            "id": spec["id"], "title": spec["title"], "location": spec["location"],
            "timeOfDay": spec["tod"], "image": f"{spec['id']}.jpg",
            "mask": f"{spec['id']}_mask.png" if spec["band"] else None,
            "credit": m["artist"], "license": m["license"], "licenseUrl": m["licenseUrl"],
            "source": m["page"],
        })
        if only and spec["id"] not in only:
            continue
        im = Image.open(os.path.join(src_dir, spec["src"])).convert("RGB")
        img = crop_16x9(im, *spec["crop"])
        img.save(os.path.join(out_dir, spec["id"] + ".jpg"), quality=86, optimize=True)
        if not spec["band"]:
            if prev_dir:
                preview(img, np.zeros((OUT_H, OUT_W), np.uint8), font_path,
                        os.path.join(prev_dir, spec["id"] + ".jpg"))
            print("done (no mask)", spec["id"])
            continue
        if "outline" in spec:
            mask = outline_mask(spec["outline"])
        else:
            mask, _ = compute_mask(img, spec["band"])
        mask = correct_mask(mask, spec.get("fill", ()), spec.get("fade"))
        # Alpha-only PNG (RGB black, A = foreground) decodes straight into an ALPHA_8 bitmap.
        rgba = np.zeros((OUT_H, OUT_W, 4), np.uint8)
        rgba[..., 3] = mask
        Image.fromarray(rgba, "RGBA").save(os.path.join(out_dir, spec["id"] + "_mask.png"),
                                          optimize=True)
        if prev_dir:
            preview(img, mask, font_path, os.path.join(prev_dir, spec["id"] + ".jpg"))
            if os.environ.get("DEBUG_MASK"):
                dbg = np.asarray(img).astype(np.float32)
                tint = np.array([255, 0, 80], np.float32)
                a = (mask.astype(np.float32) / 255.0)[..., None] * 0.45
                dbg = dbg * (1 - a) + tint * a
                Image.fromarray(dbg.astype(np.uint8)).resize((960, 540)).save(
                    os.path.join(prev_dir, spec["id"] + "_dbg.jpg"), quality=85)
        print("done", spec["id"])
    with open(os.path.join(out_dir, "catalog.json"), "w", encoding="utf-8") as f:
        json.dump({"version": 1, "wallpapers": catalog}, f, indent=1, ensure_ascii=False)


if __name__ == "__main__":
    main()
