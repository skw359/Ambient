# Asset pipeline

Offline tools that produce the assets in `app/src/main/assets` and `app/src/main/res/font`.
They need Python 3 with `numpy`, `pillow`, `scipy` and `fonttools`:

```powershell
python -m venv .venv
.venv\Scripts\python -m pip install numpy pillow scipy fonttools
```

## Wallpapers and depth masks

`wallpapers/prepare_wallpapers.py SOURCE_DIR OUT_DIR [PREVIEW_DIR] [CLOCK_FONT]`

- `SOURCE_DIR` holds the original photos plus `meta.json` (title, licence, author, page) as
  downloaded from Wikimedia Commons' API.
- Per-image settings live in `SPECS` at the top of the script: crop centre/zoom and the vertical
  band in which the skyline is searched (`band=None` ships the image without a mask).
- Outputs `<id>.jpg` (1920×1080), `<id>_mask.png` (alpha = foreground) and `catalog.json`.
- With `PREVIEW_DIR` and the clock font it also renders previews with a sample clock;
  `DEBUG_MASK=1` adds tinted mask overlays and `ONLY=id1,id2` limits the run.

Paths in `catalog.json` are relative to `assets/wallpapers/`. After adding or replacing photos,
update `ATTRIBUTION.md`.

## Personal photos

`wallpapers/import_photos.py SOURCE_DIR OUT_DIR [--width 2560] [--sheet contact.jpg]` (used by
`scripts\import-wallpapers.ps1`) applies EXIF rotation, converts HEIC/HEIF, downsizes so the photo
still covers a 16:9 frame of the given width, strips metadata (including GPS), and flags portrait or
square photos that will be heavily cropped. Needs `pillow-heif` for HEIC.

## Fonts

`fonts/make_fonts.py RobotoFlex[...].ttf OUT_DIR` instantiates Roboto Flex (OFL) at the clock and
UI settings; `fonts/make_fonts.py Montserrat[wght].ttf OUT_DIR montserrat` does the same for the
Montserrat option. Both are subset to Latin-1 plus the punctuation Ambient uses (~40 KB per file).
