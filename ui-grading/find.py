import sys, re, xml.etree.ElementTree as ET
want = sys.argv[2].lower()
exact, part = None, None
for n in ET.parse(sys.argv[1]).iter("node"):
    for a in ("text", "content-desc"):
        t = n.get(a, "").lower()
        if want and want in t:
            x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
            p = "%d %d" % ((x1 + x2) // 2, (y1 + y2) // 2)
            if t == want: exact = exact or p
            part = part or p
r = exact or part
if not r: sys.exit(1)
print(r)
