"""Prepare personal photos (JPEG, PNG, HEIC/HEIF, WebP) for Ambient.

- applies the EXIF orientation (Android's decoder would otherwise show some photos sideways),
- converts HEIC/HEIF to JPEG,
- downsizes (never upscales) so the image still covers a 16:9 frame --width px wide (default 2560),
- strips all metadata (including GPS location),
- reports photos whose shape will be heavily cropped on a 16:9 screen.

Usage:  python import_photos.py SOURCE_DIR OUT_DIR [--width 2560] [--sheet contact.jpg]
Requires: pillow, pillow-heif
"""
import argparse
import os
import sys

from PIL import Image, ImageOps

try:
    import pillow_heif

    pillow_heif.register_heif_opener()
except ImportError:  # HEIC files will be skipped with a message
    pillow_heif = None

EXTS = {".jpg", ".jpeg", ".png", ".webp", ".heic", ".heif"}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("source")
    ap.add_argument("out")
    ap.add_argument("--width", type=int, default=2560, help="target width of the 16:9 frame the photo must cover")
    ap.add_argument("--sheet", help="optional contact sheet path")
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    target_w, target_h = a.width, round(a.width * 9 / 16)
    thumbs = []
    for name in sorted(os.listdir(a.source)):
        stem, ext = os.path.splitext(name)
        if ext.lower() not in EXTS:
            continue
        if ext.lower() in {".heic", ".heif"} and pillow_heif is None:
            print(f"skip {name}: install pillow-heif for HEIC support")
            continue
        try:
            im = Image.open(os.path.join(a.source, name))
            im = ImageOps.exif_transpose(im).convert("RGB")
        except Exception as e:  # noqa: BLE001
            print(f"skip {name}: {e}")
            continue
        w, h = im.size
        # Smallest scale at which the photo still covers the 16:9 frame (Ambient centre-crops).
        scale = min(1.0, max(target_w / w, target_h / h))
        if scale < 1.0:
            im = im.resize((round(w * scale), round(h * scale)), Image.LANCZOS)
        safe = "".join(c if c.isalnum() or c in "-_" else "-" for c in stem).strip("-") or "photo"
        dest = os.path.join(a.out, safe + ".jpg")
        im.save(dest, "JPEG", quality=90, optimize=True, progressive=False)  # no EXIF written
        ratio = im.width / im.height
        note = ""
        if ratio < 1.0:
            note = "  (portrait: the TV shows only its middle third)"
        elif ratio < 1.45:
            note = "  (squarish: top and bottom will be cropped)"
        print(f"{name} -> {os.path.basename(dest)}  {im.width}x{im.height}  {os.path.getsize(dest) // 1024} KB{note}")
        thumbs.append((os.path.basename(dest), im.copy()))
    if a.sheet and thumbs:
        cols, tw, th = 4, 480, 270
        rows = (len(thumbs) + cols - 1) // cols
        sheet = Image.new("RGB", (cols * tw, rows * th), "black")
        for i, (_, t) in enumerate(thumbs):
            # Show exactly what the TV will show: a centre crop to 16:9.
            sheet.paste(ImageOps.fit(t, (tw - 6, th - 6), Image.LANCZOS), ((i % cols) * tw + 3, (i // cols) * th + 3))
        sheet.save(a.sheet, quality=85)
        print("contact sheet:", a.sheet)
    if not thumbs:
        sys.exit("No photos converted.")


if __name__ == "__main__":
    main()
