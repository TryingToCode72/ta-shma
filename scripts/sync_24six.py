#!/usr/bin/env python3
"""
Keeps allowlist.json in step with the podcasts on 24six.

1. SCAN (every 14 days, or --full): read 24six's public show pages
   (https://24six.app/preview/podcast/collection/<id>/x) for ids we haven't seen,
   and remember each show's title and host in state/24six.json.
2. MATCH (every run, a few hundred at a time): look each new show up in Apple's
   podcast directory to find its public RSS feed.
     - clear match (same title and same host)  -> added to allowlist.json
     - possible match                           -> needs-review.md (not added)
     - nothing public                           -> not-public.md (24six-only)
3. BUILD allowlist.json = matched 24six shows + manual.json - blocked.json.

config.json switches: "prevetted_csv" loads Raf's vetted 24six export (Title, Hebrew title,
Host, ..., Link) into the state; "only_prevetted" keeps the list to those shows;
"include_manual" adds manual.json; "scan_24six" turns the id scan on or off.

Standard library only, so the GitHub job needs no installs.
"""
import argparse, csv, datetime, difflib, html, json, os, re, sys, time, unicodedata
import urllib.error, urllib.parse, urllib.request

import enrich

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
STATE = os.path.join(ROOT, "state", "24six.json")
UA = "TaShmaAllowlistBot/1.0 (+https://github.com)"
SCAN_EVERY_DAYS = 14
MISSES_TO_STOP = 400          # consecutive empty ids that mean "no newer shows"
SCAN_DELAY = 0.35             # seconds between 24six page requests
APPLE_DELAY = 3.2             # Apple allows roughly 20 searches a minute
MATCH_PER_RUN = 1500


def now():
    return datetime.datetime.now(datetime.timezone.utc)


def load(path, default):
    try:
        with open(path, encoding="utf-8") as f:
            return json.load(f)
    except FileNotFoundError:
        return default


def save(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=1, sort_keys=True)
        f.write("\n")
    os.replace(tmp, path)


def fetch(url, tries=3):
    for attempt in range(tries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=30) as r:
                return r.status, r.read().decode("utf-8", "replace")
        except urllib.error.HTTPError as e:
            if e.code in (404, 410):
                return e.code, ""
            if e.code in (403, 429, 500, 502, 503, 504) and attempt < tries - 1:
                time.sleep(20 * (attempt + 1))
                continue
            return e.code, ""
        except Exception:
            if attempt < tries - 1:
                time.sleep(10 * (attempt + 1))
                continue
            return 0, ""
    return 0, ""


def strip_tags(s):
    return html.unescape(re.sub(r"<[^>]+>", " ", s)).strip()


def parse_show(page):
    """Returns {title, host, host_slug, episodes} or None if the page is not a show."""
    m = re.search(r'<meta[^>]+property=["\']og:title["\'][^>]+content=["\']([^"\']+)', page, re.I)
    title = html.unescape(m.group(1)) if m else ""
    if not title:
        m = re.search(r"<title[^>]*>(.*?)</title>", page, re.I | re.S)
        title = strip_tags(m.group(1)) if m else ""
    title = re.sub(r"\s*[|\-–]\s*24\s?six\s*$", "", title, flags=re.I).strip()
    if not title or title.lower() in ("24six", "page not found", "not found", "404"):
        m = re.search(r"<h1[^>]*>(.*?)</h1>", page, re.I | re.S)
        title = strip_tags(m.group(1)) if m else ""
    if not title or title.lower() in ("24six", "page not found", "not found", "404"):
        return None
    host, slug = "", ""
    m = re.search(r'<a[^>]+href=["\'][^"\']*/preview/podcast/artist/\d+/([^"\'/?#]*)["\'][^>]*>(.*?)</a>', page, re.I | re.S)
    if m:
        slug = m.group(1)
        host = re.sub(r"\s+", " ", strip_tags(m.group(2)))
    m = re.search(r"([\d,]+)\s+episodes", page, re.I)
    episodes = int(m.group(1).replace(",", "")) if m else None
    return {"title": title, "host": host, "host_slug": slug, "episodes": episodes}


STOP = set("the a an of and with by podcast podcasts show shiur shiurim rabbi rav r harav dr mrs ms mr".split())


def norm(s):
    s = unicodedata.normalize("NFKD", s or "").lower()
    s = re.sub(r"[֑-ׇ]", "", s)                # Hebrew vowel points
    s = re.sub(r"[^\wא-ת]+", " ", s)
    return " ".join(w for w in s.split() if w)


def tokens(s):
    return {w for w in norm(s).split() if w not in STOP and len(w) > 1}


def title_score(a, b):
    na, nb = norm(a), norm(b)
    na2 = " ".join(w for w in na.split() if w not in STOP)
    nb2 = " ".join(w for w in nb.split() if w not in STOP)
    best = max(difflib.SequenceMatcher(None, na, nb).ratio(),
               difflib.SequenceMatcher(None, na2, nb2).ratio())
    # "History for the Curious" vs "History for the Curious - The Jewish History Podcast"
    if na2 and nb2 and len(min(na2, nb2, key=len).split()) >= 2 and (nb2.startswith(na2) or na2.startswith(nb2)):
        best = max(best, 0.9)
    return best


def host_overlap(show, cand):
    mine = tokens(show.get("host", "")) | tokens(show.get("host_slug", "").replace("-", " "))
    theirs = tokens(cand.get("artistName", "")) | tokens(cand.get("collectionName", ""))
    return bool(mine & theirs)


def apple_search(term, limit=15, attribute=None):
    params = {"media": "podcast", "entity": "podcast", "limit": limit, "term": term}
    if attribute:
        params["attribute"] = attribute
    q = urllib.parse.urlencode(params)
    status, body = fetch("https://itunes.apple.com/search?" + q)
    if status != 200:
        raise RuntimeError("Apple search failed (%s)" % status)
    return [r for r in json.loads(body).get("results", []) if r.get("feedUrl")]


def match(show):
    status, cand = match_title(show, show["title"])
    he = show.get("hebrew_title", "")
    if status != "matched" and he and norm(he) != norm(show["title"]):
        time.sleep(APPLE_DELAY)
        s2, c2 = match_title(show, he)
        if s2 == "matched" or (s2 == "review" and status == "not_public"):
            return s2, c2
    return status, cand


def match_title(show, title):
    results = apple_search(title)
    if show.get("host"):
        time.sleep(APPLE_DELAY)
        results += apple_search(title + " " + show["host"])
    best, best_score = None, 0.0
    for r in results:
        sc = title_score(title, r.get("collectionName", ""))
        if host_overlap(show, r):
            sc += 0.2
        if sc > best_score:
            best, best_score = r, sc
    if not best:
        return "not_public", None
    ts = title_score(title, best.get("collectionName", ""))
    cand = {"feed": best["feedUrl"], "apple_id": best.get("collectionId"), "title": best.get("collectionName", ""),
            "author": best.get("artistName", ""), "image": best.get("artworkUrl600") or best.get("artworkUrl100", "")}
    jewish = any("juda" in g.lower() for g in best.get("genres", []))
    distinctive = len(tokens(title)) >= 3        # "Daf Yomi" alone could be anyone's
    if ts >= 0.85 and host_overlap(show, best):
        return "matched", cand
    if ts >= 0.9 and jewish and distinctive:
        return "matched", cand
    if ts >= 0.65:
        return "review", cand
    return "not_public", None


def scan(state, full, deadline):
    shows = state.setdefault("shows", {})
    known = [int(i) for i in shows]
    start = 1 if full else (max(known) + 1 if known else 1)
    top = max(known) if known else 0
    misses, i, found = 0, start, 0
    print(f"Scanning 24six from id {start}", flush=True)
    while time.time() < deadline:
        if str(i) in shows:
            i += 1
            continue
        status, page = fetch(f"https://24six.app/preview/podcast/collection/{i}/x")
        info = parse_show(page) if status == 200 else None
        if info:
            info.update(status="new", first_seen=now().date().isoformat())
            shows[str(i)] = info
            found += 1
            misses = 0
            top = max(top, i)
            if found % 100 == 0:
                print(f"  ...{found} shows found, at id {i}", flush=True)
                save(STATE, state)
        else:
            misses += 1
            if i > top and misses >= MISSES_TO_STOP:
                break
        i += 1
        time.sleep(SCAN_DELAY)
    finished = time.time() < deadline
    if finished:
        state["last_scan"] = now().isoformat()
    print(f"Scan {'finished' if finished else 'paused (time limit)'}: {found} new shows, highest id {top}", flush=True)
    return finished


def match_pending(state, deadline, limit):
    done = 0
    for sid, show in sorted(state["shows"].items(), key=lambda kv: int(kv[0])):
        if show.get("status") != "new":
            continue
        if done >= limit or time.time() > deadline:
            break
        try:
            status, cand = match(show)
        except Exception as e:
            print(f"  Apple lookup stopped: {e}", flush=True)
            break
        show["status"] = status
        if cand:
            show["match"] = cand
        done += 1
        if done % 50 == 0:
            print(f"  ...matched {done}", flush=True)
            save(STATE, state)
        time.sleep(APPLE_DELAY)
    left = sum(1 for s in state["shows"].values() if s.get("status") == "new")
    print(f"Matched {done} shows this run, {left} still waiting", flush=True)


def load_config():
    return load(os.path.join(ROOT, "config.json"), {})


def import_prevetted(state, cfg):
    """Adds every show in the vetted CSV to the state, marked prevetted."""
    path = cfg.get("prevetted_csv")
    if not path:
        return
    shows = state.setdefault("shows", {})
    added = 0
    with open(os.path.join(ROOT, path), encoding="utf-8-sig", newline="") as f:
        for row in csv.DictReader(f):
            m = re.search(r"/collection/(\d+)", row.get("Link", ""))
            if not m:
                continue
            sid = m.group(1)
            s = shows.get(sid)
            if s is None:
                s = shows[sid] = {"title": (row.get("Title") or row.get("Hebrew title") or "").strip(),
                                  "host": (row.get("Host") or "").strip(), "host_slug": "",
                                  "status": "new", "first_seen": now().date().isoformat()}
                added += 1
            he = (row.get("Hebrew title") or "").strip()
            if he:
                s["hebrew_title"] = he
            s["prevetted"] = True
    print(f"Prevetted list: {sum(1 for s in shows.values() if s.get('prevetted'))} shows ({added} new)", flush=True)


def find_org_shows(state, cfg):
    """Every podcast whose publisher or feed belongs to an organization in config.json."""
    orgs = cfg.get("organizations", [])
    found = state.setdefault("orgs", {})
    for org in orgs:
        art = re.compile(org.get("artist") or "$^", re.I)
        feed = re.compile(org.get("feed") or "$^", re.I)
        shows, failed = {}, False
        for term in org.get("searches", []):
            for attr in (None, "artistTerm"):
                try:
                    results = apple_search(term, limit=200, attribute=attr)
                except Exception as e:
                    print(f"  {org['name']}: search '{term}' failed: {e}", flush=True)
                    results, failed = [], True
                for r in results:
                    if art.search(r.get("artistName", "")) or feed.search(r.get("feedUrl", "")):
                        shows[r["feedUrl"]] = {"url": r["feedUrl"], "title": r.get("collectionName", ""),
                                               "author": r.get("artistName", ""),
                                               "image": r.get("artworkUrl600") or r.get("artworkUrl100", "")}
                time.sleep(APPLE_DELAY)
        if shows or not failed:   # keep the last good result if Apple fails this run
            found[org["name"]] = sorted(shows.values(), key=lambda x: x["title"].lower())
        print(f"{org['name']}: {len(found.get(org['name'], []))} shows", flush=True)
    lines = ["# Organization shows", "", "Every show found for each organization in `config.json`. All are on the list;",
             "to drop one, add its feed to `blocked.json`.", ""]
    for name, shows in sorted(found.items()):
        lines += [f"## {name} ({len(shows)})", "", "| Show | Publisher | Feed |", "|---|---|---|"]
        lines += [f"| {o['title']} | {o['author']} | {o['url']} |" for o in shows]
        lines.append("")
    with open(os.path.join(ROOT, "organizations.md"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


def build(state):
    cfg = load_config()
    only_pre = cfg.get("only_prevetted", False)
    manual = load(os.path.join(ROOT, "manual.json"), []) if cfg.get("include_manual", True) else []
    blocked = load(os.path.join(ROOT, "blocked.json"), [])
    blocked_keys = {key(b if isinstance(b, str) else b.get("url", "")) for b in blocked}
    approved = load(os.path.join(ROOT, "approved.json"), [])   # 24six ids approved from needs-review.md
    out, seen = [], set()

    def add(entry):
        k = key(entry["url"])
        if k and k not in seen and k not in blocked_keys:
            seen.add(k)
            out.append(entry)

    for sid, s in sorted(state.get("shows", {}).items(), key=lambda kv: kv[1]["title"].lower()):
        if only_pre and not s.get("prevetted"):
            continue
        if s.get("status") == "matched" or (s.get("status") == "review" and sid in map(str, approved)):
            c = s["match"]
            add({"url": c["feed"], "title": c["title"] or s["title"], "author": c["author"] or s["host"],
                 "image": c["image"], "source": f"24six:{sid}", "prevetted": bool(s.get("prevetted"))})
    org_cfg = {o["name"]: o for o in cfg.get("organizations", [])}
    for name, shows in sorted(state.get("orgs", {}).items()):
        if name not in org_cfg:
            continue
        art = re.compile(org_cfg[name].get("artist") or "$^", re.I)
        feed = re.compile(org_cfg[name].get("feed") or "$^", re.I)
        for o in shows:
            if not (art.search(o["author"]) or feed.search(o["url"])):
                continue   # filter tightened since this show was found
            add(dict(o, source=f"org:{name}", prevetted=False))
    # 24six shows first, so a show on both lists keeps its pre-vetted mark
    for m in manual:
        add({"url": m["url"], "title": m.get("title", ""), "author": m.get("author", ""),
             "image": m.get("image", ""), "source": "list", "prevetted": False})
    enrich.fetch_images(out, 400)
    enrich.apply(out)              # topics, descriptions and artwork for the app's Browse screen
    save(os.path.join(ROOT, "allowlist.json"),
         {"updated": now().isoformat(timespec="seconds"), "count": len(out), "shows": out})

    review = [(sid, s) for sid, s in state.get("shows", {}).items()
              if s.get("status") == "review" and sid not in map(str, approved)]
    lines = ["# Needs review", "",
             "These 24six shows have a public feed that *might* be the same show. They are **not** allowed yet.",
             "To allow one, add its 24six number to `approved.json` (for example `[1082, 3239]`).", "",
             "| 24six # | 24six show | Host | Possible match | Match host | Feed |", "|---|---|---|---|---|---|"]
    for sid, s in sorted(review, key=lambda kv: int(kv[0])):
        c = s["match"]
        lines.append(f"| {sid} | {s['title']} | {s.get('host','')} | {c['title']} | {c['author']} | {c['feed']} |")
    with open(os.path.join(ROOT, "needs-review.md"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")

    nop = [(sid, s) for sid, s in state.get("shows", {}).items() if s.get("status") == "not_public"]
    lines = ["# 24six shows with no public feed", "",
             "These can only be played inside 24six's own app, so they can't be on the list.", "",
             "| 24six # | Show | Host |", "|---|---|---|"]
    for sid, s in sorted(nop, key=lambda kv: int(kv[0])):
        lines.append(f"| {sid} | {s['title']} | {s.get('host','')} |")
    with open(os.path.join(ROOT, "not-public.md"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")
    print(f"allowlist.json: {len(out)} shows; {len(review)} need review; {len(nop)} not public", flush=True)


def key(url):
    u = (url or "").strip()
    u = re.sub(r"^[a-z]+://", "", u, flags=re.I).rstrip("/")
    host, _, path = u.partition("/")
    host = host.lower()
    if host.endswith(":443"):
        host = host[:-4]
    if host.startswith("www."):
        host = host[4:]
    return host + ("/" + path if path else "")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--full", action="store_true", help="rescan every id from 1")
    ap.add_argument("--force-scan", action="store_true", help="scan now even if 14 days haven't passed")
    ap.add_argument("--minutes", type=float, default=320, help="stop work after this many minutes")
    ap.add_argument("--build-only", action="store_true")
    a = ap.parse_args()
    deadline = time.time() + a.minutes * 60
    state = load(STATE, {"shows": {}})
    cfg = load_config()
    import_prevetted(state, cfg)
    if not a.build_only and cfg.get("scan_24six", True):
        last = state.get("last_scan")
        due = (not last) or (now() - datetime.datetime.fromisoformat(last)).days >= SCAN_EVERY_DAYS
        if a.full or a.force_scan or due or state.get("scan_unfinished"):
            finished = scan(state, a.full, deadline - 60 * 60)   # leave an hour for matching
            state["scan_unfinished"] = not finished
            save(STATE, state)
        else:
            print(f"Next 24six scan is due {SCAN_EVERY_DAYS} days after {last}", flush=True)
    if not a.build_only:
        find_org_shows(state, cfg)
        match_pending(state, deadline - 120, MATCH_PER_RUN)
        state["last_run"] = now().isoformat()
        save(STATE, state)
    build(state)


if __name__ == "__main__":
    sys.exit(main())
