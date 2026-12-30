#!/usr/bin/env python3
"""
Writes the newest episode titles of every allowed show to one small file, so the app can search
all shows without reading 1,500 feeds itself.

Usage: titles.py OUT.gz [--limit N]

Gzipped UTF-8 text:
  tashma-titles<TAB>1<TAB>minutes since 1970
  S<TAB>key of the show's feed                      (as in Store.key)
  minutes since 1970<TAB>seconds long<TAB>title<TAB>audio address      (newest first, up to PER_SHOW, or MORE)
"""
import concurrent.futures, email.utils, gzip, html, json, os, re, sys, time, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from enrich import key          # noqa: E402

PER_SHOW, MORE = 25, 75          # the best known 300 shows keep more
MAX_FEED = 30_000_000
UA = "TaShmaAllowlistBot/1.0 (+https://github.com)"
ITEM = re.compile(r"<item[\s>].*?</item>", re.S | re.I)
ENCLOSURE = re.compile(r"<enclosure\b[^>]*?\burl\s*=\s*(\"[^\"]*\"|'[^']*')", re.S | re.I)


def tag(item, name):
    m = re.search(r"<%s(?:\s[^>]*)?>(.*?)</%s>" % (name, name), item, re.S | re.I)
    if not m:
        return ""
    t = m.group(1).strip()
    cd = re.fullmatch(r"<!\[CDATA\[(.*?)\]\]>", t, re.S)
    return (cd.group(1) if cd else html.unescape(t)).strip()


def seconds(s):
    try:
        t = 0
        for p in s.split(":"):
            t = t * 60 + int(float(p or 0))
        return t if 0 < t < 86400 else 0
    except ValueError:
        return 0


def minutes(s):
    try:
        return max(0, int(email.utils.parsedate_to_datetime(s).timestamp() // 60))
    except (TypeError, ValueError, OverflowError):
        return 0


def episodes(xml, deep=False):
    """[(minutes, seconds, title, url)], newest first"""
    out = []
    for item in ITEM.findall(xml):
        m = ENCLOSURE.search(item)
        title = re.sub(r"\s+", " ", html.unescape(tag(item, "title"))).strip()
        url = html.unescape(m.group(1)[1:-1]).strip() if m else ""
        if not title or not url.startswith("http") or re.search(r"\s", url):
            continue
        out.append((minutes(tag(item, "pubDate")), seconds(tag(item, "itunes:duration")), title[:200], url))
    out.sort(key=lambda e: -e[0])          # keeps the feed's order where there are no dates
    return out[:MORE if deep else PER_SHOW]


def read(url):
    for wait in (0, 5):
        time.sleep(wait)
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept-Encoding": "gzip"})
            with urllib.request.urlopen(req, timeout=40) as r:
                data = r.read(MAX_FEED)
                if r.headers.get("Content-Encoding") == "gzip":
                    data = gzip.decompress(data)
            m = re.search(rb"encoding=[\"']([\w-]+)", data[:200])
            try:
                return data.decode(m.group(1).decode() if m else "utf-8", "replace")
            except LookupError:
                return data.decode("utf-8", "replace")
        except Exception as e:
            err = e
    raise err


def one(show):
    try:
        return show, episodes(read(show["url"]), 0 < show.get("rank", 0) <= 300), None
    except Exception as e:
        return show, [], str(e)


def before(path):
    """What the last run found, for shows that can't be reached this time."""
    out, k = {}, None
    try:
        with gzip.open(path, "rt", encoding="utf-8") as f:
            next(f)
            for line in f:
                p = line.rstrip("\n").split("\t")
                if p[0] == "S":
                    k = p[1]
                    out[k] = []
                elif len(p) == 4:
                    out[k].append((int(p[0]), int(p[1]), p[2], p[3]))
    except (OSError, StopIteration, ValueError):
        pass
    return out


def main(path, limit):
    with open(os.path.join(ROOT, "allowlist.json"), encoding="utf-8") as f:
        shows = json.load(f)["shows"]
    shows = shows[:limit] if limit else shows
    old, lines, n, failed = before(path), [], 0, 0
    with concurrent.futures.ThreadPoolExecutor(24) as ex:
        for show, eps, err in ex.map(one, shows):
            k = key(show["url"])
            if err:
                failed += 1
                print("  %s: %s" % (show["title"], err))
                eps = old.get(k, [])
            if not eps:
                continue
            lines.append("S\t" + k)
            lines += ["%d\t%d\t%s\t%s" % e for e in eps]
            n += len(eps)
    if not limit and n < 5000:
        sys.exit("Only %d titles: something is wrong, keeping the old file" % n)
    with open(path, "wb") as raw, gzip.GzipFile(fileobj=raw, mode="wb", compresslevel=9, mtime=0) as f:
        f.write(("tashma-titles\t1\t%d\n" % (time.time() // 60) + "\n".join(lines) + "\n").encode("utf-8"))
    print("%d titles from %d shows, %d couldn't be read, %d KB" % (n, len(shows), failed, os.path.getsize(path) // 1024))


if __name__ == "__main__":
    main(sys.argv[1], int(sys.argv[3]) if sys.argv[2:3] == ["--limit"] else 0)
