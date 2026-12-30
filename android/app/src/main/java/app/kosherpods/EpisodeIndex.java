package app.kosherpods;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Titles of every episode of the shows that were followed or opened, so search can go through
 * all of them without reading whole feeds again. One small file per show.
 */
final class EpisodeIndex {
    private static final Map<String, List<Episode>> MEM = new HashMap<>();

    private static File file(Context c, String feedUrl) { return Net.cacheFile(c, "index", Store.key(feedUrl)); }

    /** A show's feed has another address now. What is known of its episodes stays, to recognise them by. */
    static void moved(Context c, String fromKey, String toKey) {
        File from = file(c, fromKey), to = file(c, toKey);
        if (from.exists() && !to.exists() && !from.renameTo(to)) return;
        synchronized (MEM) { MEM.remove(fromKey); MEM.remove(toKey); }
    }

    static boolean has(Context c, Show s) { return file(c, s.feedUrl).exists(); }

    static void write(Context c, String feedUrl, List<Episode> eps) {
        moved(c, feedUrl, eps);
        JSONArray a = new JSONArray();
        try {
            for (int i = 0; i < Math.min(4000, eps.size()); i++) {
                Episode e = eps.get(i);
                a.put(new JSONObject().put("t", e.title).put("a", e.audioUrl).put("pm", e.pubMillis).put("du", e.duration)
                        .put("i", e.imageUrl).put("l", e.link).put("x", true).put("g", e.guid));
            }
        } catch (org.json.JSONException ignored) {
            return;
        }
        byte[] now = a.toString().getBytes(StandardCharsets.UTF_8);
        if (java.util.Arrays.equals(now, Net.readFile(file(c, feedUrl)))) { file(c, feedUrl).setLastModified(System.currentTimeMillis()); return; }        // nothing to show again
        Net.writeFile(file(c, feedUrl), now);
        synchronized (MEM) { MEM.remove(Store.key(feedUrl)); }
        version++;
    }

    /** Publishers change hosts, and with them the address of every episode. Its id in the feed stays the same: carry the listener's place over. */
    private static void moved(Context c, String feedUrl, List<Episode> eps) {
        byte[] d = Net.readFile(file(c, feedUrl));
        if (d == null) return;
        Map<String, String> now = new HashMap<>(), to = new HashMap<>();
        java.util.Set<String> twice = new java.util.HashSet<>(), here = new java.util.HashSet<>(), before = new java.util.HashSet<>();
        for (Episode e : eps) {
            here.add(e.audioUrl);
            if (!e.guid.isEmpty() && now.put(e.guid, e.audioUrl) != null) twice.add(e.guid);            // not really an id
        }
        Store store = new Store(c);
        java.util.Set<String> listed = new java.util.HashSet<>();
        Library lib = new Library(c);
        for (List<Episode> l : java.util.Arrays.asList(lib.queue(), lib.saved(), lib.history(), lib.downloads(), lib.nextUp())) for (Episode e : l) listed.add(e.audioUrl);
        for (String[] p : lib.playlists()) for (Episode e : lib.playlist(p[0])) listed.add(e.audioUrl);
        try {
            JSONArray a = new JSONArray(new String(d, StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) if (!before.add(a.getJSONObject(i).optString("g"))) twice.add(a.getJSONObject(i).optString("g"));
            for (int i = 0; i < a.length(); i++) {
                String was = a.getJSONObject(i).getString("a"), id = a.getJSONObject(i).optString("g"), is = twice.contains(id) || here.contains(was) ? null : now.get(id);
                if (is != null && !is.equals(was) && (listed.contains(was) || store.knows(was))) to.put(was, is);
            }
        } catch (Exception ignored) {
            return;
        }
        if (to.isEmpty()) return;
        store.renamed(to);
        Net.MAIN.post(() -> PlayerService.renamed(to));
    }

    static boolean contains(Context c, Show s, String audioUrl) { for (Episode e : read(c, s)) if (e.audioUrl.equals(audioUrl)) return true; return false; }

    private static int held;

    private static List<Episode> read(Context c, Show s) {
        synchronized (MEM) { if (MEM.containsKey(s.key())) return MEM.get(s.key()); }
        List<Episode> out = new ArrayList<>();
        byte[] d = Net.readFile(file(c, s.feedUrl));
        if (d == null) return out;
        try {
            JSONArray a = new JSONArray(new String(d, StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) out.add(Episode.fromJson(a.getJSONObject(i)).withShow(s));
        } catch (Exception ignored) {
        }
        synchronized (MEM) { if (held > 40_000) { MEM.clear(); held = 0; } MEM.put(s.key(), out); held += out.size(); }
        return out;
    }

    /** Goes up when a show's titles were read afresh. */
    static volatile int version;

    private static List<Show> indexed(Context c, Store store) {
        java.io.File[] have = file(c, "x").getParentFile().listFiles();
        java.util.Set<String> names = new java.util.HashSet<>();
        if (have != null) for (File f : have) names.add(f.getName());
        List<Show> out = new ArrayList<>();
        for (Show s : store.shows()) if (names.contains(s.fileName())) out.add(s);
        return out;
    }

    /** Blocking. Matches in allowed shows only: closest titles first, then followed shows, then the newest. */
    static List<Episode> find(Context c, Store store, String query, int max) {
        final List<Episode> hits = new ArrayList<>();
        final Map<Episode, Integer> score = new java.util.IdentityHashMap<>();
        final String q = Search.fold(query);
        if (q.length() < 2) return hits;
        final String[] words = q.split(" ");
        final long now = System.currentTimeMillis();
        final java.util.Set<String> once = new java.util.HashSet<>();
        final Titles.Found rate = e -> {
            if (!once.add(e.audioUrl)) return;
            String t = " " + e.folded() + " ";
            int n = 0;
            if (Search.all(e.folded(), words)) n = t.equals(" " + q + " ") ? 8 : t.startsWith(" " + q + " ") ? 6 : t.contains(" " + q + " ") ? 4 : 0;
            else if (!Search.all(e.folded(), words)) n -= 3;              // partly from the show's name
            if (store.isMine(e.feedUrl)) n += 3;
            long days = (now - e.pubMillis) / 86400000L;
            n += days < 14 ? 3 : days < 90 ? 2 : days < 400 ? 1 : 0;
            score.put(e, n);
            hits.add(e);
        };
        // some words may be the show's: "elefant temurah 5". At least one has to be the episode's own
        final Show[] of = new Show[1];
        final boolean[] named = new boolean[words.length];
        final Titles.In both = (s, title) -> {
            if (of[0] != s) { of[0] = s; for (int i = 0; i < words.length; i++) named[i] = Search.find(s.folded(), words[i]) >= 0; }
            boolean own = false;
            for (int i = 0; i < words.length; i++) {
                if (own && named[i]) continue;
                if (Search.find(title, words[i]) >= 0) own = true;
                else if (!named[i]) return false;
            }
            return own;
        };
        java.util.Set<String> done = new java.util.HashSet<>();
        for (Show s : indexed(c, store)) {
            if (fresh(c, store, s)) done.add(s.key());
            int n = 0;
            for (Episode e : read(c, s)) if (n < 200 && both.ok(s, e.folded())) { rate.add(e); n++; }
        }
        Titles.each(c, store, done, both, 25, rate);
        Collections.sort(hits, (x, y) -> { int d = score.get(y) - score.get(x); return d != 0 ? d : Long.compare(y.pubMillis, x.pubMillis); });
        return hits.size() > max ? new ArrayList<>(hits.subList(0, max)) : hits;
    }

    /** Blocking. Unplayed episodes that pass the test, at most two a show, followed shows first and then the newest. */
    static List<Episode> pick(Context c, final Store store, Titles.Test test, int max) {
        final List<Episode> hits = new ArrayList<>();
        java.util.Set<String> done = new java.util.HashSet<>();
        for (Show s : indexed(c, store)) {
            int n = 0;
            if (fresh(c, store, s)) done.add(s.key());
            for (Episode e : read(c, s)) if (n < 2 && test.ok(e.folded()) && !store.played(e.audioUrl)) { hits.add(e); n++; }
        }
        Titles.each(c, store, done, test, 1, e -> { if (!store.played(e.audioUrl)) hits.add(e); });
        java.util.Set<String> once = new java.util.HashSet<>();            // the same shiur given again a year later
        Collections.sort(hits, (x, y) -> {
            int d = (store.isMine(y.feedUrl) ? 1 : 0) - (store.isMine(x.feedUrl) ? 1 : 0);
            return d != 0 ? d : Long.compare(y.pubMillis, x.pubMillis);
        });
        for (java.util.Iterator<Episode> it = hits.iterator(); it.hasNext(); ) { Episode e = it.next(); if (!once.add(Store.key(e.feedUrl) + "/" + e.folded())) it.remove(); }
        return hits.size() > max ? new ArrayList<>(hits.subList(0, max)) : hits;
    }

    /** Followed shows are read every few hours; the titles of one that was only opened once may be older than the shared file. */
    private static boolean fresh(Context c, Store store, Show s) { return store.isMine(s) || file(c, s.feedUrl).lastModified() > Titles.written(c); }
}
