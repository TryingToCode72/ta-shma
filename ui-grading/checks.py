#!/usr/bin/env python3
"""Measurable checks on one screenshot run: python3 checks.py <run folder>. Needs Pillow."""
import collections, glob, os, re, sys, xml.etree.ElementTree as ET
from PIL import Image

DENSITY = {"f21": 1.5, "phone": 1.75, "atom": 1.0}
MIN_DP = {"f21": 34, "phone": 44, "atom": 36}


def lum(p):
    f = lambda v: v / 3294.6 if v <= 10 else ((v / 255 + 0.055) / 1.055) ** 2.4
    return 0.2126 * f(p[0]) + 0.7152 * f(p[1]) + 0.0722 * f(p[2])


def contrast(im, box):
    """Text against its surroundings: the commonest colour, and the furthest colour that covers at least 1.5%."""
    c = im.crop(box)
    if c.width < 4 or c.height < 4:
        return None
    n = c.width * c.height
    cols = sorted(c.quantize(12).convert("RGB").getcolors(256) or [], reverse=True)
    bg = lum(cols[0][1])
    best = 1
    for k, col in cols[1:]:
        if k / n > 0.015:
            a, b = sorted((lum(col), bg), reverse=True)
            best = max(best, (a + 0.05) / (b + 0.05))
    return best


def main(run):
    total = collections.Counter()
    for x in sorted(glob.glob(os.path.join(run, "*.xml"))):
        name = os.path.basename(x)[:-4]
        dev = name.split("-")[0]
        d = DENSITY.get(dev, 2)
        if not os.path.exists(x[:-4] + ".png"):
            continue
        im = Image.open(x[:-4] + ".png").convert("RGB")
        W, H = im.size
        if dev == "atom":                       # its pictures have black bars above and below and may be larger than the dump
            s = W / 240
            im = im.resize((240, round(H / s)))
            off = max(0, (im.height - 432) // 2)
            im = im.crop((0, off, 240, off + 432))
            W, H = im.size
        for n in ET.parse(x).iter("node"):
            if n.get("package") != "app.kosherpods":
                continue
            x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
            if x2 <= x1 or y2 <= y1:
                continue
            w, h, t = (x2 - x1) / d, (y2 - y1) / d, n.get("text", "")
            cut = y1 <= 0 or y2 >= H - 1 or x2 >= W - 1 or x1 <= 0      # partly scrolled away: size means nothing
            spoken = t or n.get("content-desc") or any(c.get("text") or c.get("content-desc") for c in n.iter("node"))
            if n.get("clickable") == "true" and not cut and h > 8 and min(w, h) < MIN_DP[dev]:
                print(f"SMALL    {name}: {w:.0f}x{h:.0f}dp {spoken and (t or n.get('content-desc'))!r}"); total["small"] += 1
            if n.get("clickable") == "true" and not spoken:
                print(f"UNNAMED  {name}: {n.get('class')} {n.get('bounds')}"); total["unnamed"] += 1
            if t and h > 6 and not cut and n.get("class", "").endswith("TextView"):
                c = contrast(im, (x1, y1, x2, y2))
                if c and c < 4.5:
                    print(f"CONTRAST {name}: {c:.1f}:1 {t[:50]!r}"); total["contrast"] += 1
    for f in glob.glob(os.path.join(run, "*-crash.txt")) + glob.glob(os.path.join(run, "*-warnings.txt")):
        s = open(f, errors="replace").read()
        if "app.kosherpods" in s and "FATAL" in s:
            print("CRASH    " + os.path.basename(f) + "\n" + s[:1500]); total["crash"] += 1
        if "ANR in app.kosherpods" in s:
            print("FROZEN   " + os.path.basename(f)); total["anr"] += 1
    print(dict(total))


main(sys.argv[1])
