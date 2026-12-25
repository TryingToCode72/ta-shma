#!/usr/bin/env python3
"""Makes the files Pocket Casts would export, from real feeds of allowed shows, and what importing them must give.
Usage: make.py <Pocket Casts database schema .json> <allowlist.json> <titles.gz> <outdir>
The schema is Pocket Casts' own (github.com/Automattic/pocket-casts-android, modules/services/model/schemas)."""
import email.utils, gzip, json, os, re, shutil, sqlite3, sys, urllib.request, uuid, zipfile
import xml.etree.ElementTree as ET
from xml.sax.saxutils import quoteattr

SCHEMA, ALLOW, TITLES, OUT = sys.argv[1:5]
NOW = 1766600000000
IT = '{http://www.itunes.com/dtds/podcast-1.0.dtd}'
os.makedirs(OUT, exist_ok=True)


def key(u):  # as Store.key
    u = u.strip().split('://')[-1].rstrip('/')
    h, s, p = u.partition('/')
    h = re.sub(r'^www\.', '', re.sub(r':443$', '', h.lower()))
    return h + s + p


def words(s): return re.sub(r'[^a-z0-9\u05d0-\u05ea]+', ' ', s.lower()).strip()


def feed(show):
    try:
        req = urllib.request.Request(show['url'], headers={'User-Agent': 'TaShma/1.0 (Android podcast player)'})
        root = ET.fromstring(urllib.request.urlopen(req, timeout=20).read())
    except Exception as e:
        print('skip', show['title'], e)
        return None
    ch, eps, urls, titles = root.find('channel'), [], set(), set()
    if ch is None: return None
    for i in ch.findall('item'):
        enc, d = i.find('enclosure'), i.findtext('pubDate')
        if enc is None or not d: continue
        try: t = int(email.utils.parsedate_to_datetime(d.strip()).timestamp() * 1000)
        except Exception: continue
        title, url = (i.findtext('title') or '').strip(), enc.get('url', '').strip()
        if not title or words(title) in titles or url.split('?')[0] in urls or not words(title): continue
        titles.add(words(title)); urls.add(url.split('?')[0])
        eps.append({'title': title, 'url': url, 'pub': t})
    eps.sort(key=lambda e: -e['pub'])
    return {'title': (ch.findtext('title') or '').strip(), 'author': (ch.findtext(IT + 'author') or '').strip(), 'eps': eps}


allow = json.load(open(ALLOW))['shows']
names = {}
for s in allow: names.setdefault(words(s['title']), []).append(s)
indexed = {l[2:].strip() for l in gzip.open(TITLES, 'rt', encoding='utf-8') if l.startswith('S\t')}
same, other = [], []
for s in allow[::7]:
    if len(same) >= 4 and other: break
    if key(s['url']) not in indexed or len(names[words(s['title'])]) > 1 or not words(s['title']): continue
    f = feed(s)
    if not f or len(f['eps']) < 12: continue
    f['url'], f['list'] = s['url'], s['title']
    if words(f['title']) == words(s['title']):
        if len(same) < 4: same.append(f)
    elif words(f['title']) not in names and not other: other.append(f)
assert len(same) == 4 and other, (len(same), len(other))
A, B, C, D = same
R = other[0]                                         # called something else on the list
X = {'title': 'Not An Allowed Show At All', 'author': 'Nobody', 'eps': [{'title': 'Bad %d' % i, 'url': 'https://example.com/bad%d.mp3' % i, 'pub': NOW - i * 86400000} for i in range(15)]}
print('same name:', [f['title'] for f in same], '| other name:', R['title'], '->', R['list'])
shows = [A, B, C, D, R, X]
for s in shows: s['id'] = str(uuid.uuid5(uuid.NAMESPACE_URL, s['title']))
for s in shows:
    for e in s['eps']: e.update(id=str(uuid.uuid5(uuid.NAMESPACE_URL, s['id'] + e['title'])), status=1, at=0, star=0, heard=0, show=s, was=e['url'])


def ep(s, n, **kw): s['eps'][n].update(kw); return s['eps'][n]


# what the listener did in Pocket Casts
ep(A, 0, status=2, at=754.5, heard=NOW - 1000)
ep(A, 1, status=3, at=0, heard=NOW - 90000000)
ep(A, 3, status=2, at=60, heard=NOW - 5000, was='https://dts.podtrac.com/redirect.mp3/' + A['eps'][3]['url'].split('://')[1].split('?')[0] + '?updated=99')   # address with a tracker in front
ep(B, 2, star=1); ep(B, 4, star=1, status=3)
ep(C, 0, status=2, at=300, heard=NOW - 7000)                             # not followed, but allowed
ep(R, 1, status=2, at=1234, heard=NOW - 9000, was='https://old-host.example.com/moved.mp3')      # found by title and date
ep(X, 0, status=2, at=500, heard=NOW, star=1)
queue = [B['eps'][5], X['eps'][1], A['eps'][6], R['eps'][2]]
playlist = [A['eps'][7], X['eps'][2], D['eps'][3]]
gone = {'title': 'An episode the publisher took down', 'was': 'https://example.com/gone.mp3', 'pub': NOW - 10**10, 'id': str(uuid.uuid4()), 'status': 3, 'at': 0, 'star': 0, 'heard': NOW - 10**9, 'show': A}
followed = [A, B, D, R, X]
effects = {A['id']: (1, 1.5, 30, 15), B['id']: (0, 2.0, 0, 0)}           # B's speed isn't switched on

expect = {
    'mine': sorted(key(s['url']) for s in (A, B, D, R)),
    'places': {A['eps'][0]['url']: 754500, A['eps'][3]['url']: 60000, C['eps'][0]['url']: 300000, R['eps'][1]['url']: 1234000},
    'done': sorted([A['eps'][1]['url'], B['eps'][4]['url']]),
    'saved': sorted([B['eps'][2]['url'], B['eps'][4]['url']]),
    'queue': [e['url'] for e in queue if e['show'] is not X],
    'playlist': ['Erev Shabbos', [e['url'] for e in playlist if e['show'] is not X]],
    'history': [A['eps'][0]['url'], A['eps'][3]['url'], C['eps'][0]['url'], R['eps'][1]['url'], A['eps'][1]['url']],
    'speed': {key(A['url']): 1.5}, 'intro': {key(A['url']): 30}, 'outro': {key(A['url']): 15},
}
json.dump(expect, open(OUT + '/expect.json', 'w'), indent=1)
json.dump({'mine': expect['mine']}, open(OUT + '/expect-opml.json', 'w'), indent=1)
every = [e for s in shows for e in s['eps']] + [gone]


def insert(db, table, row):
    """Fills columns that must have a value but aren't given one."""
    for _, n, t, must, default, _ in db.execute('PRAGMA table_info(%s)' % table):
        if must and default is None and n not in row and n != '_id' and n != 'id': row[n] = '' if t == 'TEXT' else 0
    db.execute('INSERT INTO %s (%s) VALUES (%s)' % (table, ','.join(row), ','.join('?' * len(row))), list(row.values()))


def android():
    d = OUT + '/db'; shutil.rmtree(d, True); os.makedirs(d)
    db = sqlite3.connect(d + '/pocketcasts')
    db.execute('PRAGMA journal_mode=WAL'); db.execute('PRAGMA wal_autocheckpoint=0')
    for t in json.load(open(SCHEMA))['database']['entities']: db.execute(t['createSql'].replace('${TABLE_NAME}', t['tableName']))
    db.commit(); db.execute('PRAGMA wal_checkpoint(TRUNCATE)')
    for s in shows:
        on, speed, intro, outro = effects.get(s['id'], (0, 1.0, 0, 0))
        insert(db, 'podcasts', dict(uuid=s['id'], title=s['title'], author=s['author'], podcast_url='https://example.com', subscribed=int(s in followed),
                                    override_global_effects=on, playback_speed=speed, start_from=intro, skip_last=outro))
    for e in every:
        insert(db, 'podcast_episodes', dict(uuid=e['id'], podcast_id=e['show']['id'], title=e['title'], download_url=e['was'], published_date=e['pub'], played_up_to=e['at'],
                                            playing_status=e['status'], starred=e['star'], last_playback_interaction_date=e['heard'] or None))
    for n, e in enumerate(queue): insert(db, 'up_next_episodes', dict(episodeUuid=e['id'], position=n, title=e['title'], downloadUrl=e['was'], publishedDate=e['pub'], podcastUuid=e['show']['id']))
    insert(db, 'playlists', dict(uuid='p1', title='Erev Shabbos', manual=1, deleted=0, sortPosition=0))
    insert(db, 'playlists', dict(uuid='p2', title='New Releases', manual=0, deleted=0, sortPosition=1))
    for n, e in enumerate(playlist): insert(db, 'manual_playlist_episodes', dict(playlist_uuid='p1', episode_uuid=e['id'], podcast_uuid=e['show']['id'], title=e['title'], download_url=e['was'], published_at=e['pub'], sort_position=n))
    db.commit()
    assert os.path.getsize(d + '/pocketcasts-wal') > 0     # as the app leaves it: the newest changes only in the -wal file
    with zipfile.ZipFile(OUT + '/android.zip', 'w', zipfile.ZIP_DEFLATED) as z:
        z.writestr('logs.txt', 'log'); z.writestr('preferences.xml', '<map/>')
        for f in sorted(os.listdir(d)): z.write(d + '/' + f, f)
    db.close()


def iphone():
    f = OUT + '/ios.sqlite3'
    if os.path.exists(f): os.remove(f)
    db = sqlite3.connect(f)
    db.executescript('''
    CREATE TABLE SJPodcast (id INTEGER PRIMARY KEY, addedDate REAL NOT NULL, uuid TEXT NOT NULL, title TEXT, author TEXT, subscribed INTEGER NOT NULL DEFAULT 1, playbackSpeed REAL NOT NULL DEFAULT 1,
      startFrom INTEGER NOT NULL DEFAULT 0, skipLast INTEGER NOT NULL DEFAULT 0, overrideGlobalEffects INTEGER NOT NULL DEFAULT 0, wasDeleted INTEGER NOT NULL DEFAULT 0);
    CREATE TABLE SJEpisode (id INTEGER PRIMARY KEY, addedDate REAL NOT NULL, uuid TEXT NOT NULL, podcastUuid TEXT NOT NULL, podcast_id INTEGER NOT NULL, title TEXT, downloadUrl TEXT, publishedDate REAL,
      playedUpTo REAL NOT NULL DEFAULT 0, playingStatus INTEGER NOT NULL, keepEpisode INTEGER NOT NULL DEFAULT 0, playedUpToModified INTEGER NOT NULL DEFAULT 0, playingStatusModified INTEGER NOT NULL DEFAULT 0,
      keepEpisodeModified INTEGER NOT NULL DEFAULT 0, starredModified INTEGER NOT NULL DEFAULT 0, lastPlaybackInteractionDate REAL);
    CREATE TABLE SJFilteredPlaylist (id INTEGER PRIMARY KEY, manual INTEGER NOT NULL DEFAULT 0, playlistName TEXT NOT NULL, sortPosition INTEGER NOT NULL DEFAULT 0, uuid TEXT NOT NULL, wasDeleted INTEGER NOT NULL DEFAULT 0);
    CREATE TABLE SJPlaylistEpisode (id INTEGER PRIMARY KEY, episodePosition INTEGER NOT NULL DEFAULT 0, episodeUuid TEXT NOT NULL, playlist_id INTEGER NOT NULL, upcoming INTEGER NOT NULL DEFAULT 0,
      timeModified INTEGER NOT NULL DEFAULT 0, wasDeleted INTEGER NOT NULL DEFAULT 0, title TEXT, podcastUuid TEXT, playlist_uuid TEXT);''')
    for s in shows:
        on, speed, intro, outro = effects.get(s['id'], (0, 1.0, 0, 0))
        insert(db, 'SJPodcast', dict(uuid=s['id'], title=s['title'], author=s['author'], subscribed=int(s in followed), overrideGlobalEffects=on, playbackSpeed=speed, startFrom=intro, skipLast=outro))
    for e in every:
        insert(db, 'SJEpisode', dict(uuid=e['id'], podcastUuid=e['show']['id'], title=e['title'], downloadUrl=e['was'], publishedDate=e['pub'] / 1000, playedUpTo=e['at'], playingStatus=e['status'],
                                     keepEpisode=e['star'], lastPlaybackInteractionDate=e['heard'] / 1000 or None))
    for n, e in enumerate(queue): insert(db, 'SJPlaylistEpisode', dict(episodeUuid=e['id'], episodePosition=n, playlist_id=1, title=e['title'], podcastUuid=e['show']['id']))
    insert(db, 'SJFilteredPlaylist', dict(uuid='p1', playlistName='Erev Shabbos', manual=1))
    for n, e in enumerate(playlist): insert(db, 'SJPlaylistEpisode', dict(episodeUuid=e['id'], episodePosition=n, playlist_id=1, playlist_uuid='p1', title=e['title'], podcastUuid=e['show']['id']))
    db.commit(); db.close()
    with zipfile.ZipFile(OUT + '/ios.zip', 'w', zipfile.ZIP_DEFLATED) as z:
        z.writestr('Pocket Casts Export/info.txt', 'x'); z.write(f, 'Pocket Casts Export/export.pcasts/database.sqlite3')


android(); iphone()
with open(OUT + '/shows.opml', 'w', encoding='utf-8') as o:
    o.write("<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n<opml version=\"1.0\"><head><title>Pocket Casts Feeds</title></head><body><outline text=\"feeds\">")
    for s in followed: o.write('<outline type="rss" text=%s xmlUrl=%s />' % (quoteattr(s['title']), quoteattr(s.get('url', 'https://example.com/feed'))))
    o.write('</outline></body></opml>')
# a database made to hang whoever reads it
evil = sqlite3.connect(':memory:')
evil.executescript('CREATE TABLE podcast_episodes (uuid TEXT); CREATE VIEW podcasts AS WITH RECURSIVE r(uuid) AS (SELECT 1 UNION ALL SELECT uuid + 1 FROM r) SELECT uuid FROM r;')
with zipfile.ZipFile(OUT + '/evil.zip', 'w') as z: z.writestr('pocketcasts', evil.serialize())
open(OUT + '/junk.zip', 'wb').write(b'PK not a zip at all')
