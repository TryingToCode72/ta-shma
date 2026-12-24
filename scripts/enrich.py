#!/usr/bin/env python3
"""
Adds what the app's Home and Browse screens need to each show in the allowed list:
  topics   which Browse tiles it belongs to   (lists/show-info.json, the 24six export, then the title)
  about    one line about the show            (same places)
  rank     position in the top list           (manual.json)
  image    artwork, when the list has none    (read from the show's own feed, kept in state/images.json)

Never adds or removes a show. sync_24six.py calls apply() on every build.
Run directly with --fetch-images N to look up artwork for up to N shows that have none.
"""
import concurrent.futures, csv, html, json, os, re, sys, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
IMAGES = os.path.join(ROOT, "state", "images.json")
UA = "TaShmaAllowlistBot/1.0 (+https://github.com)"

# Browse tile id -> what in a category name or a title puts a show there
TOPICS = [
    ("daf",       r"daf yomi|gemara|talmud",                     r"\bdaf\b|gemara|talmud|masechta|masechet|דף|גמרא|מסכת"),
    ("mishna",    r"mishna|rambam",                              r"mishna|rambam|maimonid|משנה|רמב"),
    ("parsha",    r"parsha|chumash",                             r"pars?h|torah portion|chumash|פרש|חומש"),
    ("halacha",   r"halacha",                                    r"halach|halakh|shulchan|kitzur|הלכ|שולחן"),
    ("tanach",    r"tanach",                                     r"tanach|tanakh|navi\b|neviim|tehillim|psalms|mishlei|megill|תנ.?ך|נביא|תהל|משלי"),
    ("chassidus", r"chassidus|kabbalah",                         r"tanya|chass?id|sich[ao]|likk?utei|breslov|maamar|kabbal|zohar|חסיד|תניא|ליקוטי|שיח"),
    ("mussar",    r"mussar|emunah|inspiration|growth|hashkafa|thought", r"mussar|emunah|bitachon|chizuk|inspir|mesillas|shmuz|hashkaf|avos\b|avot\b|chov[oa]s|hal[e]?vavos|derech hashem|gates of trust|ch[ao]fetz|orchos|אמונ|מוסר|חיזוק|בטחון"),
    ("tefillah",  r"tefillah",                                   r"tefil|prayer|daven|siddur|תפיל"),
    ("yomtov",    r"holiday|yom tov|moadim",                     r"shabb[oa]s|shabbat|holiday|yom tov|chanukah|purim|pesach|haggadah|elul|yamim|sukk|moadim|מועד|שבת"),
    ("history",   r"history",                                    r"histor|היסטורי"),
    ("interviews",r"interviews|entertainment",                   r"interview|conversation|schmooz"),
    ("family",    r"chinuch|parenting|family|marriage",          r"parent|chinuch|marriage|shalom bayis|family|חינוך|שלום בית"),
    ("kids",      r"children",                                   r"\bkids?\b|children|bedtime|ילד"),
    ("business",  r"business|finance",                           r"business|money|entrepreneur|parnas"),
    ("news",      r"news|current",                               r"\bnews\b|headlines|חדשות"),
]


def key(url):
    u = re.sub(r"^[a-z]+://", "", (url or "").strip(), flags=re.I).rstrip("/")
    host, _, path = u.partition("/")
    host = host.lower()
    host = host[:-4] if host.endswith(":443") else host
    host = host[4:] if host.startswith("www.") else host
    return host + ("/" + path if path else "")


def load(path, default):
    try:
        with open(path, encoding="utf-8") as f:
            return json.load(f)
    except FileNotFoundError:
        return default


def topics_for(category, title):
    cat = [t for t, c, _ in TOPICS if re.search(c, category or "", re.I)]
    ttl = [t for t, _, p in TOPICS if re.search(p, title or "", re.I)]
    out = ttl + [t for t in cat if t not in ttl]
    # Hebrew is its own tile: mostly Hebrew letters in the title, or tagged so
    letters = re.findall(r"[^\W\d_]", title or "")
    if re.search(r"hebrew", category or "", re.I) or (letters and sum("א" <= c <= "ת" for c in letters) > len(letters) / 2):
        out.append("hebrew")
    return out


def csv_info(cfg):
    """24six id -> (category, description)"""
    path = cfg.get("prevetted_csv")
    out = {}
    if path and os.path.exists(os.path.join(ROOT, path)):
        with open(os.path.join(ROOT, path), encoding="utf-8-sig", newline="") as f:
            for row in csv.DictReader(f):
                m = re.search(r"/collection/(\d+)", row.get("Link", ""))
                if m:
                    out[m.group(1)] = (row.get("Categories") or "", (row.get("Description") or "").strip())
    return out


def clean(s, n=220):
    s = re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", s or ""))).strip()
    return s if len(s) <= n else s[:n].rsplit(" ", 1)[0].rstrip(",.;:") + "…"


def apply(shows):
    cfg = load(os.path.join(ROOT, "config.json"), {})
    info = load(os.path.join(ROOT, "lists", "show-info.json"), {})
    images = load(IMAGES, {})
    by_id = csv_info(cfg)
    ranks = {key(m["url"]): m["rank"] for m in load(os.path.join(ROOT, "manual.json"), []) if m.get("rank")}
    for s in shows:
        k = key(s["url"])
        i = info.get(k, {})
        src = s.get("source", "")
        cat24, about24 = by_id.get(src.split(":", 1)[1], ("", "")) if src.startswith("24six:") else ("", "")
        s["topics"] = topics_for(i.get("c", "") + "; " + cat24, s.get("title", ""))
        about = clean(i.get("a") or about24)
        if about:
            s["about"] = about
        if k in ranks:
            s["rank"] = ranks[k]
        if not s.get("image") and images.get(k):
            s["image"] = images[k]
    return shows


def feed_image(url):
    try:
        req = urllib.request.Request(url, headers={"User-Agent": UA})
        with urllib.request.urlopen(req, timeout=25) as r:
            head = r.read(200_000).decode("utf-8", "replace")
    except Exception as e:
        return url, None, str(e)
    chan = head.split("<item", 1)[0]
    m = re.search(r"<itunes:image[^>]+href=[\"']([^\"']+)", chan) or re.search(r"<image>.*?<url>\s*([^<\s]+)", chan, re.S) \
        or re.search(r"<itunes:image[^>]+href=[\"']([^\"']+)", head)
    return url, html.unescape(m.group(1)) if m else None, None


def fetch_images(shows, limit):
    images = load(IMAGES, {})
    todo = [s["url"] for s in shows if not s.get("image") and key(s["url"]) not in images][:limit]
    ok = 0
    with concurrent.futures.ThreadPoolExecutor(12) as ex:
        for url, img, err in ex.map(feed_image, todo):
            if img:
                images[key(url)] = img
                ok += 1
            elif err is None:
                images[key(url)] = ""      # feed has no artwork: don't ask again
    with open(IMAGES, "w", encoding="utf-8") as f:
        json.dump(images, f, ensure_ascii=False, indent=1, sort_keys=True)
        f.write("\n")
    print(f"Artwork: looked up {len(todo)}, found {ok}", flush=True)


if __name__ == "__main__":
    path = os.path.join(ROOT, "allowlist.json")
    d = load(path, {"shows": []})
    if "--fetch-images" in sys.argv:
        fetch_images(d["shows"], int(sys.argv[sys.argv.index("--fetch-images") + 1]))
    apply(d["shows"])
    with open(path, "w", encoding="utf-8") as f:
        json.dump(d, f, ensure_ascii=False, indent=1, sort_keys=True)
        f.write("\n")
    n = len(d["shows"])
    print(f"{n} shows: {sum(1 for s in d['shows'] if s['topics'])} with topics, "
          f"{sum(1 for s in d['shows'] if s.get('image'))} with artwork, {sum(1 for s in d['shows'] if s.get('about'))} with a description")
