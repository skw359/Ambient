"""Instance + subset variable fonts into small static fonts for the app.

Usage:
    python make_fonts.py RobotoFlex[...].ttf OUTDIR              # default family
    python make_fonts.py Montserrat[wght].ttf OUTDIR montserrat  # Montserrat option
"""
import sys, os
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer
from fontTools import subset

SRC, OUT = sys.argv[1], sys.argv[2]
FAMILY = sys.argv[3] if len(sys.argv) > 3 else "roboto"
os.makedirs(OUT, exist_ok=True)

# Latin-1 + punctuation used by the UI (middle dot, degree, bullets, dashes, quotes, ellipsis, arrows)
UNICODES = list(range(0x20, 0x7F)) + list(range(0xA0, 0x180)) + [
    0x2013, 0x2014, 0x2018, 0x2019, 0x201C, 0x201D, 0x2022, 0x2026, 0x2039, 0x203A,
    0x2190, 0x2191, 0x2192, 0x2193, 0x2212, 0x00B7, 0x00B0, 0x2009, 0x202F, 0x2122,
]

ROBOTO = {
    # name: axis locations
    "ambient_clock": {"wght": 460, "wdth": 72, "opsz": 144, "GRAD": 0, "YTFI": 788},
    "ambient_text_regular": {"wght": 420, "wdth": 100, "opsz": 18},
    "ambient_text_medium": {"wght": 540, "wdth": 100, "opsz": 18},
    "ambient_text_semibold": {"wght": 640, "wdth": 100, "opsz": 18},
}

MONTSERRAT = {
    "montserrat_clock": {"wght": 400},
    "montserrat_text_regular": {"wght": 400},
    "montserrat_text_medium": {"wght": 500},
    "montserrat_text_semibold": {"wght": 600},
}

INSTANCES = MONTSERRAT if FAMILY == "montserrat" else ROBOTO

for name, loc in INSTANCES.items():
    font = TTFont(SRC)
    axes = {a.axisTag: a.defaultValue for a in font["fvar"].axes}
    axes.update(loc)
    static = instancer.instantiateVariableFont(font, axes, updateFontNames=False)
    opts = subset.Options()
    opts.layout_features = ["kern", "liga", "tnum", "lnum", "case"]
    opts.name_IDs = ["*"]
    opts.notdef_outline = True
    opts.hinting = False
    s = subset.Subsetter(opts)
    s.populate(unicodes=UNICODES)
    s.subset(static)
    path = os.path.join(OUT, name + ".ttf")
    static.save(path)
    print(name, os.path.getsize(path))
