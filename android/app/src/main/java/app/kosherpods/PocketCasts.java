package app.kosherpods;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.os.CancellationSignal;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Brings a listener over from Pocket Casts. Reads either file that app can make:
 *  - "Export database", a zip with its whole database (Android or iPhone): shows, places, Up Next, starred, history, playlists
 *  - "Export OPML": the followed shows only (other podcast apps make this file too)
 * Only shows on the allowed list come over, and never by adding to it. Episodes are looked up in their show's
 * own feed, and what is kept is the feed's episode, so a file can't bring in audio of its own.
 */
final class PocketCasts {
    static final class Sub {
        String id = "", title = "", author = "", feed = "";
        boolean followed = true;
        float speed;
        int intro, outro;
        Show show;                                   // the allowed show it is, or null
        final List<Ep> recent = new ArrayList<>();   // to recognise a show that goes by another name here
    }

    static final class Ep {
        String title = "", audio = "";
        long pub, heard, starredAt;
        int ms;
        boolean going, done, starred;
        int queue = -1;
        Sub sub;
    }

    /** What a file holds, and how much of it can come over. */
    static final class Found {
        final List<Sub> subs = new ArrayList<>();
        final List<Ep> eps = new ArrayList<>();
        final Map<String, List<Ep>> playlists = new LinkedHashMap<>();
        boolean whole;                               // a database, not only a list of shows

        List<Sub> follow() { List<Sub> l = new ArrayList<>(); for (Sub s : subs) if (s.followed && s.show != null) l.add(s); return l; }

        List<String> leftOut() {
            List<String> l = new ArrayList<>();
            for (Sub s : subs) if (s.followed && s.show == null) l.add(s.title.isEmpty() ? s.feed : s.title);
            Collections.sort(l, String.CASE_INSENSITIVE_ORDER);
            return l;
        }

        private static boolean allowed(Ep e) { return e.sub != null && e.sub.show != null; }
        int going() { int n = 0; for (Ep e : eps) if (allowed(e) && e.going) n++; return n; }
        int done() { int n = 0; for (Ep e : eps) if (allowed(e) && e.done) n++; return n; }
        int starred() { int n = 0; for (Ep e : eps) if (allowed(e) && e.starred) n++; return n; }
        int queued() { int n = 0; for (Ep e : eps) if (allowed(e) && e.queue >= 0) n++; return n; }
        int lists() { int n = 0; for (List<Ep> l : playlists.values()) for (Ep e : l) if (allowed(e)) { n++; break; } return n; }
    }

    static final class Result {
        int shows, going, done, starred, queued, lists, missing;
        final List<String> unreached = Collections.synchronizedList(new ArrayList<String>());
    }

    interface Progress { void at(int done, int of); }

    /** For the file and all that is unpacked from it, together. */
    private static final long MAX_BYTES = 300L << 20;
    /** Left free on the phone. */
    private static final long SPARE_BYTES = 50L << 20;
    private static final long QUERY_MS = 60_000;

    // ---- reading ----

    /** Blocking. Understands the file and finds its shows on the allowed list. Changes nothing. */
    static Found read(Context c, InputStream in) throws Exception {
        Store store = new Store(c);
        if (store.shows().isEmpty()) Sync.run(c);
        File dir = new File(c.getCacheDir(), "import");
        clear(dir);
        dir.mkdirs();
        try {
            File f = new File(dir, "file");
            long[] left = {Math.min(MAX_BYTES, dir.getUsableSpace() - SPARE_BYTES)};
            copy(in, f, left);
            Found out = new Found();
            if (starts(f, "SQLite format 3")) database(f, out);
            else if (starts(f, "PK")) unzip(f, dir, out, left);
            else try (InputStream i = new FileInputStream(f)) { opml(i, out); }
            match(c, store, out);
            return out;
        } finally {
            clear(dir);                              // it may hold more about the listener than is needed here
        }
    }

    /** More than a listener's own database would be, or than this phone has room for. */
    static final class TooLarge extends IOException { }

    private static void clear(File dir) {
        File[] l = dir.listFiles();
        if (l != null) for (File f : l) f.delete();
        dir.delete();
    }

    /** left[0] is how much more may be written. */
    private static void copy(InputStream in, File to, long[] left) throws IOException {
        try (OutputStream o = new FileOutputStream(to)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) {
                if ((left[0] -= n) < 0) throw new TooLarge();
                o.write(b, 0, n);
            }
        }
    }

    private static boolean starts(File f, String with) throws IOException {
        try (InputStream i = new FileInputStream(f)) { return starts(i, with); }
    }

    private static boolean starts(InputStream i, String with) throws IOException {
        for (int k = 0; k < with.length(); k++) if (i.read() != with.charAt(k)) return false;
        return true;
    }

    private static void unzip(File zip, File dir, Found out, long[] left) throws Exception {
        try (ZipFile z = new ZipFile(zip)) {
            ZipEntry db = null, list = null;
            for (Enumeration<? extends ZipEntry> all = z.entries(); all.hasMoreElements(); ) {
                ZipEntry e = all.nextElement();
                if (e.isDirectory()) continue;
                String n = e.getName().toLowerCase(java.util.Locale.ROOT);
                if (n.endsWith(".opml")) list = e;
                try (InputStream i = new BufferedInputStream(z.getInputStream(e))) {
                    if (starts(i, "SQLite format 3") && (db == null || e.getSize() > db.getSize())) db = e;
                }
            }
            if (db != null) {
                File f = new File(dir, "pc.db");
                try (InputStream i = z.getInputStream(db)) { copy(i, f, left); }
                // the newest changes may still be in the file next to it
                ZipEntry wal = z.getEntry(db.getName() + "-wal");
                if (wal != null) try (InputStream i = z.getInputStream(wal)) { copy(i, new File(dir, "pc.db-wal"), left); }
                database(f, out);
            } else if (list != null) {
                try (InputStream i = z.getInputStream(list)) { opml(i, out); }
            } else throw new Exception("Nothing from Pocket Casts in this zip");
        }
    }

    static void opml(InputStream in, Found out) throws Exception {
        XmlPullParser p = Xml.newPullParser();
        try { p.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true); } catch (Exception ignored) { }
        p.setInput(in, null);
        boolean is = false;
        for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
            if (ev != XmlPullParser.START_TAG) continue;
            if ("opml".equalsIgnoreCase(p.getName())) is = true;
            if (!is || !"outline".equalsIgnoreCase(p.getName())) continue;
            String url = p.getAttributeValue(null, "xmlUrl"), title = p.getAttributeValue(null, "text");
            if (url == null) continue;               // a folder
            if (title == null || title.isEmpty()) title = p.getAttributeValue(null, "title");
            Sub s = new Sub();
            s.feed = url.trim();
            s.title = title == null ? "" : title.trim();
            if (!s.feed.isEmpty() || !s.title.isEmpty()) out.subs.add(s);
        }
        if (!is) throw new Exception("Not a list of shows");
    }

    /** The Android and iPhone apps name everything differently. A column that isn't there reads as empty. */
    private static void database(File f, Found out) throws Exception {
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(f.getPath(), null, SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS, x -> { })) {
            final CancellationSignal stop = new CancellationSignal();        // a file made to trouble the app could keep a query going for ever
            final Runnable late = stop::cancel;
            Net.MAIN.postDelayed(late, QUERY_MS);
            try {
                out.whole = true;
                if (has(db, "podcast_episodes")) tables(db, stop, out, false);
                else if (has(db, "SJEpisode")) tables(db, stop, out, true);
                else throw new Exception("Not a Pocket Casts database");
            } finally {
                Net.MAIN.removeCallbacks(late);
            }
        }
    }

    private static boolean has(SQLiteDatabase db, String table) {
        try (Cursor c = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", new String[]{table})) { return c.moveToFirst(); }
    }

    /** SELECT with NULL for each column this version of the app doesn't have. "a|b" takes the first that isn't empty. */
    private static Cursor pick(SQLiteDatabase db, CancellationSignal stop, String table, String rest, String[] args, String... cols) {
        if (!has(db, table)) throw new SQLiteException("No table " + table);         // a view of that name could be anything
        Set<String> have = new HashSet<>();
        try (Cursor c = db.rawQuery("PRAGMA table_info(" + table + ")", null)) { while (c.moveToNext()) have.add(c.getString(1)); }
        StringBuilder q = new StringBuilder("SELECT ");
        for (int i = 0; i < cols.length; i++) {
            StringBuilder one = new StringBuilder("COALESCE(");
            for (String n : cols[i].split("\\|")) if (have.contains(n)) one.append("NULLIF(").append(n).append(",0),");
            q.append(i == 0 ? "" : ",").append(one).append("NULL,NULL)");
        }
        return db.rawQuery(q + " FROM " + table + " " + rest, args, stop);
    }

    private static String text(Cursor c, int i) { String s = c.isNull(i) ? null : c.getString(i); return s == null ? "" : s.trim(); }

    /** Android keeps milliseconds, iPhone seconds. */
    private static long time(Cursor c, int i) { double t = c.isNull(i) ? 0 : c.getDouble(i); return t <= 0 ? 0 : (long) (t < 1e11 ? t * 1000 : t); }

    private static void tables(SQLiteDatabase db, CancellationSignal stop, Found out, boolean ios) {
        Map<String, Sub> subs = new HashMap<>();
        try (Cursor c = ios
                ? pick(db, stop, "SJPodcast", "", null, "uuid", "title", "author", "subscribed", "overrideGlobalEffects", "playbackSpeed", "startFrom", "skipLast", "wasDeleted")
                : pick(db, stop, "podcasts", "", null, "uuid", "title", "author", "subscribed", "override_global_effects", "playback_speed", "start_from", "skip_last", "is_deleted")) {
            while (c.moveToNext()) {
                Sub s = new Sub();
                s.id = text(c, 0);
                s.title = text(c, 1);
                s.author = text(c, 2);
                s.followed = c.getInt(3) != 0 && c.getInt(8) == 0;
                float speed = c.getInt(4) != 0 ? (float) c.getDouble(5) : 0;
                s.speed = speed > 0 ? Math.max(0.5f, Math.min(3f, speed)) : 0;
                s.intro = Math.max(0, Math.min(3600, c.getInt(6)));
                s.outro = Math.max(0, Math.min(3600, c.getInt(7)));
                subs.put(s.id, s);
                out.subs.add(s);
            }
        }
        String table = ios ? "SJEpisode" : "podcast_episodes", of = ios ? "podcastUuid" : "podcast_id", when = ios ? "publishedDate" : "published_date";
        boolean lists = has(db, ios ? "SJPlaylistEpisode" : "manual_playlist_episodes"), next = ios ? lists : has(db, "up_next_episodes");
        String want = ios
                ? "WHERE playingStatus IN (2,3) OR keepEpisode=1" + (lists ? " OR uuid IN (SELECT episodeUuid FROM SJPlaylistEpisode)" : "")
                : "WHERE playing_status IN (2,3) OR starred=1" + (next ? " OR uuid IN (SELECT episodeUuid FROM up_next_episodes)" : "") + (lists ? " OR uuid IN (SELECT episode_uuid FROM manual_playlist_episodes)" : "");
        Map<String, Ep> eps = new HashMap<>();
        try (Cursor c = ios
                ? pick(db, stop, table, want, null, "uuid", "podcastUuid", "title", "downloadUrl", "publishedDate", "playedUpTo", "playingStatus", "keepEpisode", "lastPlaybackInteractionDate|playedUpToModified|playingStatusModified", "starredModified|keepEpisodeModified")
                : pick(db, stop, table, want, null, "uuid", "podcast_id", "title", "download_url", "published_date", "played_up_to", "playing_status", "starred", "last_playback_interaction_date|played_up_to_modified|playing_status_modified", "last_starred_date|starred_modified")) {
            while (c.moveToNext()) {
                Ep e = episode(subs, text(c, 1), text(c, 2), text(c, 3), time(c, 4));
                e.ms = (int) Math.max(0, Math.min(Integer.MAX_VALUE, c.getDouble(5) * 1000));
                e.done = c.getInt(6) == 3;
                e.going = c.getInt(6) == 2 && e.ms > 0;
                e.starred = c.getInt(7) == 1;
                e.heard = time(c, 8);
                e.starredAt = time(c, 9);
                eps.put(text(c, 0), e);
                out.eps.add(e);
            }
        }
        if (next) try (Cursor c = ios
                ? pick(db, stop, "SJPlaylistEpisode", "WHERE playlist_id=1 AND wasDeleted=0 ORDER BY episodePosition", null, "episodeUuid", "podcastUuid", "title", "none", "none", "playlist_uuid")
                : pick(db, stop, "up_next_episodes", "ORDER BY position", null, "episodeUuid", "podcastUuid", "title", "downloadUrl", "publishedDate", "none")) {
            for (int n = 0; c.moveToNext(); n++) if (text(c, 5).isEmpty()) listed(c, 0, subs, eps, out).queue = n;
        }
        if (lists) try (Cursor l = ios
                ? pick(db, stop, "SJFilteredPlaylist", "WHERE manual=1 AND wasDeleted=0 ORDER BY sortPosition", null, "uuid", "playlistName")
                : pick(db, stop, "playlists", "WHERE manual=1 AND deleted=0 ORDER BY sortPosition", null, "uuid", "title")) {
            while (l.moveToNext()) {
                List<Ep> in = new ArrayList<>();
                String[] id = {text(l, 0)};
                try (Cursor c = ios
                        ? pick(db, stop, "SJPlaylistEpisode", "WHERE playlist_uuid=? AND wasDeleted=0 ORDER BY episodePosition", id, "episodeUuid", "podcastUuid", "title", "none", "none")
                        : pick(db, stop, "manual_playlist_episodes", "WHERE playlist_uuid=? ORDER BY sort_position", id, "episode_uuid", "podcast_uuid", "title", "download_url", "published_at")) {
                    while (c.moveToNext()) in.add(listed(c, 0, subs, eps, out));
                }
                String name = text(l, 1);
                if (name.isEmpty() || in.isEmpty()) continue;
                List<Ep> same = out.playlists.get(name);
                if (same == null) out.playlists.put(name, in); else same.addAll(in);
            }
        } catch (SQLiteException ignored) {      // before Pocket Casts had playlists of this kind
        }
        for (Sub s : out.subs) if (s.followed) try (Cursor c = pick(db, stop, table, "WHERE " + of + "=? ORDER BY " + when + " DESC LIMIT 25", new String[]{s.id}, "title", ios ? "downloadUrl" : "download_url", when)) {
            while (c.moveToNext()) {
                Ep e = new Ep();
                e.title = text(c, 0);
                e.audio = text(c, 1);
                e.pub = time(c, 2);
                s.recent.add(e);
            }
        }
    }

    private static Ep episode(Map<String, Sub> subs, String show, String title, String audio, long pub) {
        Ep e = new Ep();
        e.sub = subs.get(show);
        e.title = title;
        e.audio = audio;
        e.pub = pub;
        return e;
    }

    /** A row of a list. Pocket Casts may not have the episode itself any more. */
    private static Ep listed(Cursor c, int id, Map<String, Sub> subs, Map<String, Ep> eps, Found out) {
        Ep e = eps.get(text(c, id));
        if (e != null) return e;
        e = episode(subs, text(c, id + 1), text(c, id + 2), text(c, id + 3), time(c, id + 4));
        eps.put(text(c, id), e);
        out.eps.add(e);
        return e;
    }

    // ---- which allowed show is it ----

    private static void match(Context c, Store store, Found f) {
        Map<String, List<Show>> byTitle = new HashMap<>();
        for (Show s : store.shows()) {
            List<Show> l = byTitle.get(s.foldedTitle());
            if (l == null) byTitle.put(s.foldedTitle(), l = new ArrayList<>());
            l.add(s);
        }
        List<Sub> lost = new ArrayList<>();
        Map<Sub, Show> guess = new HashMap<>();
        for (Sub s : f.subs) {
            if (!s.feed.isEmpty()) s.show = store.find(s.feed);
            if (s.show == null && !s.title.isEmpty()) s.show = named(s, byTitle.get(Search.fold(s.title)));
            if (s.show != null && s.show.foldedTitle().equals(Search.fold(s.title)) && !s.recent.isEmpty() && !sameHost(s, s.show) && (s.feed.isEmpty() || store.find(s.feed) == null)) {
                guess.put(s, s.show);               // "Daf Yomi" is the name of many: its episodes decide
                s.show = null;
            }
            if (s.show == null && !s.recent.isEmpty()) lost.add(s);
        }
        if (!lost.isEmpty()) byEpisodes(c, store, lost);
        for (Map.Entry<Sub, Show> g : guess.entrySet()) if (g.getKey().show == null && Search.fold(g.getKey().title).split(" ").length > 3) g.getKey().show = g.getValue();      // a long name is hardly chance
    }

    /** Do they name the same host, as far as can be told? One word in common will do: "Rabbi A. Cohen", "Cohen, Avi". */
    private static boolean sameHost(Sub s, Show x) {
        String a = Search.fold(s.author), b = x.foldedAuthor();
        if (a.isEmpty() || b.isEmpty() || a.contains(b) || b.contains(a)) return true;
        List<String> in = java.util.Arrays.asList(b.split(" "));
        for (String w : a.split(" ")) if (w.length() > 3 && !w.equals("rabbi") && in.contains(w)) return true;
        return false;
    }

    /** The show of that name. Where several share it, the host decides. */
    private static Show named(Sub s, List<Show> same) {
        if (same == null || Search.fold(s.title).isEmpty()) return null;
        if (same.size() == 1) return same.get(0);
        String host = Search.fold(s.author);
        for (Show x : same) if (!host.isEmpty() && x.foldedAuthor().equals(host)) return x;
        return null;
    }

    /** The list may call a show something else than its feed does. Its newest episodes give it away. */
    private static void byEpisodes(Context c, Store store, List<Sub> lost) {
        Titles.now(c);
        final Map<String, List<Sub>> having = new HashMap<>();
        for (Sub s : lost) for (Ep e : s.recent) {
            String t = Search.fold(e.title);
            if (t.isEmpty()) continue;
            List<Sub> l = having.get(t);
            if (l == null) having.put(t, l = new ArrayList<>());
            if (!l.contains(s)) l.add(s);
        }
        final Map<Sub, Map<Show, Integer>> votes = new HashMap<>();
        Titles.each(c, store, new HashSet<String>(), having::containsKey, 60, e -> {
            Show show = store.find(e.feedUrl);
            for (Sub s : having.get(e.folded())) for (Ep r : s.recent) {
                if (!Search.fold(r.title).equals(e.folded())) continue;
                int n = bare(r.audio).equals(bare(e.audioUrl)) ? 2 : near(r.pub, e.pubMillis) ? 1 : 0;
                if (n == 0) continue;
                Map<Show, Integer> v = votes.get(s);
                if (v == null) votes.put(s, v = new HashMap<>());
                v.put(show, n + (v.containsKey(show) ? v.get(show) : 0));
                break;
            }
        });
        for (Map.Entry<Sub, Map<Show, Integer>> v : votes.entrySet()) {
            int best = 1;                            // one episode of the same name and day could be chance
            for (Map.Entry<Show, Integer> x : v.getValue().entrySet()) if (x.getValue() > best) { best = x.getValue(); v.getKey().show = x.getKey(); }
        }
    }

    private static boolean near(long a, long b) { return a > 0 && b > 0 && Math.abs(a - b) < 36 * 3_600_000L; }

    private static final Pattern HOST = Pattern.compile("[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)*\\.[a-zA-Z]{2,}(:\\d+)?"), AUDIO = Pattern.compile("(?i).*\\.(mp3|m4a|aac|ogg|opus|wav|mp4|m4b)");

    /** An address without what changes: http or https, tracking services put in front, and what follows the "?". */
    static String bare(String url) {
        String u = url;
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        String[] w = u.split("/");
        int from = 0;
        for (int i = 0; i < w.length - 1; i++) if (HOST.matcher(w[i]).matches() && !AUDIO.matcher(w[i]).matches()) from = i;
        StringBuilder out = new StringBuilder();
        for (int i = from; i < w.length; i++) out.append(i == from ? w[i].toLowerCase(java.util.Locale.ROOT) : "/" + w[i]);
        return out.toString();
    }

    // ---- bringing it over ----

    /** Blocking. Adds to what is here and takes nothing away; the later place in an episode wins. */
    static Result bring(final Context c, final Found f, final Progress progress) throws InterruptedException {
        final Store store = new Store(c);
        final Library lib = new Library(c);
        final Result r = new Result();
        lib.setImportLeft(3);
        for (Sub s : f.follow()) {
            if (!store.isAllowed(s.show.feedUrl)) continue;                     // the list may have changed meanwhile
            store.setMine(s.show.feedUrl, true);
            r.shows++;
            if (s.speed > 0 && lib.showSpeed(s.show.feedUrl) <= 0) lib.setShowSpeed(s.show.feedUrl, s.speed);
            if (s.intro > 0 && lib.introSec(s.show.feedUrl) == 0) lib.setIntroSec(s.show.feedUrl, s.intro);
            if (s.outro > 0 && lib.outroSec(s.show.feedUrl) == 0) lib.setOutroSec(s.show.feedUrl, s.outro);
        }
        // the episodes, one feed at a time
        final Map<Show, List<Ep>> by = new LinkedHashMap<>();
        int file = 17;
        for (Ep e : f.eps) file = file * 31 + (e.audio + e.title + e.starred + e.queue + e.ms + e.done).hashCode();
        Set<String> had = lib.imported(file), left = new HashSet<>();
        for (Ep e : f.eps) if (Found.allowed(e) && !had.contains(e.sub.show.key())) left.add(e.sub.show.key());
        if (left.isEmpty()) had.clear();             // all of it came over before: they want it again
        for (Ep e : f.eps) if (Found.allowed(e) && store.isAllowed(e.sub.show.feedUrl) && !had.contains(e.sub.show.key())) {      // the rest of a file is brought once: much may have been heard since
            List<Ep> l = by.get(e.sub.show);
            if (l == null) by.put(e.sub.show, l = new ArrayList<>());
            l.add(e);
        }
        final Map<Ep, Episode> real = Collections.synchronizedMap(new HashMap<Ep, Episode>());
        final AtomicInteger n = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(3);
        progress.at(0, by.size());
        for (final Map.Entry<Show, List<Ep>> x : by.entrySet()) pool.execute(() -> {
            try {
                int gone = find(FeedParser.load(c, x.getKey().feedUrl).episodes, x.getKey(), x.getValue(), real);
                synchronized (r) { r.missing += gone; heard(store, lib, x.getValue(), real, r); }
            } catch (Throwable e) {                  // no connection, or out of memory on a huge feed
                r.unreached.add(x.getKey().name());
            }
            progress.at(n.incrementAndGet(), by.size());
        });
        pool.shutdown();
        pool.awaitTermination(2, TimeUnit.HOURS);

        // the lists keep their order across shows, so they wait for all of them
        List<Ep> starred = new ArrayList<>(), queue = new ArrayList<>();
        for (Ep e : f.eps) {
            if (real.get(e) == null) continue;
            if (e.starred) { starred.add(e); r.starred++; }
            if (e.queue >= 0 && !store.played(real.get(e).audioUrl)) { queue.add(e); r.queued++; }
        }
        Collections.sort(starred, (a, b) -> Long.compare(b.starredAt, a.starredAt));
        Collections.sort(queue, (a, b) -> a.queue - b.queue);
        lib.join("saved", episodes(starred, real));
        lib.join("queue", episodes(queue, real));
        for (Map.Entry<String, List<Ep>> l : f.playlists.entrySet()) {
            List<Episode> in = episodes(l.getValue(), real);
            if (in.isEmpty()) continue;
            String id = null;
            for (String[] p : lib.playlists()) if (p[1].equalsIgnoreCase(l.getKey())) id = p[0];
            lib.join("pl:" + (id != null ? id : lib.newPlaylist(l.getKey())), in);
            r.lists++;
        }
        for (Show s : by.keySet()) if (!r.unreached.contains(s.name())) had.add(s.key());
        lib.setImported(file, had);
        lib.setLastFeedCheck(0);                     // so Home fills up with the new shows
        Downloads.queue(c);
        Widget.update(c);
        lib.setImportLeft(0);
        return r;
    }

    /** Places, played marks and history of one show, kept as soon as its feed is read: Android may stop the app at any time. */
    private static void heard(Store store, Library lib, List<Ep> eps, Map<Ep, Episode> real, Result r) {
        List<Episode> done = new ArrayList<>(), heard = new ArrayList<>();
        Map<String, Integer> places = new HashMap<>();
        for (Ep e : eps) {
            Episode is = real.get(e);
            if (is == null) continue;
            if (e.done) { done.add(is); r.done++; }
            if (e.going) { places.put(is.audioUrl, e.ms); r.going++; }
            if (e.going || e.done && e.heard > 0) { is.heardAt = e.heard > 0 ? e.heard : Math.max(1, is.pubMillis); heard.add(is); }
        }
        if (!places.isEmpty()) store.addPlaces(places);
        if (!done.isEmpty()) store.setAllPlayed(done, true);
        if (!heard.isEmpty()) lib.joinHistory(heard);
    }

    private static List<Episode> episodes(List<Ep> l, Map<Ep, Episode> real) {
        List<Episode> out = new ArrayList<>();
        for (Ep e : l) if (real.get(e) != null) out.add(real.get(e));
        return out;
    }

    /** Finds each in the feed: by address, else by title and date. Returns how many aren't there any more. */
    static int find(List<Episode> feed, Show show, List<Ep> want, Map<Ep, Episode> to) {
        Map<String, Episode> byUrl = new HashMap<>();
        Map<String, List<Episode>> byTitle = new HashMap<>();
        Set<String> twice = new HashSet<>();
        for (Episode e : feed) {
            if (byUrl.put(bare(e.audioUrl), e) != null) twice.add(bare(e.audioUrl));          // the part after "?" tells them apart
            List<Episode> l = byTitle.get(e.folded());
            if (l == null) byTitle.put(e.folded(), l = new ArrayList<>());
            l.add(e);
        }
        int missing = 0;
        for (Ep w : want) {
            String u = bare(w.audio);
            Episode hit = w.audio.isEmpty() || twice.contains(u) ? null : byUrl.get(u);
            List<Episode> same = byTitle.get(Search.fold(w.title));
            if (hit == null && same != null && !w.title.isEmpty()) {
                for (Episode e : same) if (near(w.pub, e.pubMillis)) { hit = e; break; }
                if (hit == null && same.size() == 1 && (w.pub == 0 || same.get(0).pubMillis == 0)) hit = same.get(0);
            }
            if (hit == null) missing++; else to.put(w, hit.withShow(show).brief());
        }
        return missing;
    }
}
