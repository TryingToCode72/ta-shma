package app.kosherpods;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Up Next queue, downloaded episodes, playback settings and per-show settings.
 */
final class Library {
    private final SharedPreferences p;
    /** Kept apart because they are big or written often, and each file is saved whole. */
    private final SharedPreferences feedStore, stats;

    private final Context app;

    Library(Context c) {
        app = c.getApplicationContext();
        p = app.getSharedPreferences("kosherpods_library", Context.MODE_PRIVATE);
        feedStore = app.getSharedPreferences("kosherpods_latest", Context.MODE_PRIVATE);
        stats = app.getSharedPreferences("kosherpods_stats", Context.MODE_PRIVATE);
    }

    private SharedPreferences home(String key) { return key.equals("latest") ? feedStore : p; }

    // ---- Up Next ----
    /** Parsed lists, so rows can ask "is this queued?" without re-reading JSON. */
    private static final java.util.Map<String, List<Episode>> CACHE = new java.util.HashMap<>();
    /** Goes up on every change, so screens know to redraw. */
    static int version;

    private List<Episode> readList(String key) {
        synchronized (CACHE) {
            List<Episode> hit = CACHE.get(key);
            if (hit == null) CACHE.put(key, hit = parse(key));
            return new ArrayList<>(hit);
        }
    }

    private static boolean has(List<Episode> l, String audioUrl) {
        for (Episode e : l) if (e.audioUrl.equals(audioUrl)) return true;
        return false;
    }

    private List<Episode> parse(String key) {
        List<Episode> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(home(key).getString(key, p.getString(key, "[]")));
            for (int i = 0; i < a.length(); i++) out.add(Episode.fromJson(a.getJSONObject(i)));
        } catch (Exception ignored) {
        }
        return out;
    }

    private void writeList(String key, List<Episode> list) {
        synchronized (CACHE) { CACHE.put(key, new ArrayList<>(list)); }
        version++;
        JSONArray a = new JSONArray();
        for (Episode e : list) a.put(e.toJson());
        home(key).edit().putString(key, a.toString()).apply();
        if (home(key) != p && p.contains(key)) p.edit().remove(key).apply();       // moved out of the shared file
    }

    List<Episode> queue() { synchronized (Library.class) { return readList("queue"); } }

    /** What puts Up Next back as it was before the change just made, leaving alone what happens to it from now on. */
    Runnable undoer(final List<Episode> before) {
        final List<Episode> after = queue();
        return () -> {
            synchronized (Library.class) {
                List<Episode> now = queue(), out = new ArrayList<>();
                PlayerService s = PlayerService.get();
                String playing = s == null || s.episode() == null ? "" : s.episode().audioUrl;
                for (Episode e : before) if (has(now, e.audioUrl) || !has(after, e.audioUrl) && !e.audioUrl.equals(playing)) out.add(e);
                for (Episode e : now) if (!has(before, e.audioUrl) && !has(after, e.audioUrl)) out.add(e);          // came in since
                setQueue(out);
            }
        };
    }

    void setQueue(List<Episode> q) { synchronized (Library.class) { writeList("queue", q); } }

    boolean inQueue(String audioUrl) {
        synchronized (Library.class) {
            return has(queue(), audioUrl);
        }
    }

    /** Adds to the top (next) or the end. Moves it if already queued. */
    void enqueue(Episode e, boolean next) {
        synchronized (Library.class) {
            List<Episode> q = queue();
            for (int i = q.size() - 1; i >= 0; i--) if (q.get(i).audioUrl.equals(e.audioUrl)) q.remove(i);
            if (next) q.add(0, e.brief()); else q.add(e.brief());
            setQueue(q);
        }
    }

    /** The same for many at once, in the order given, with a single write. */
    void enqueueAll(List<Episode> l, boolean next) {
        synchronized (Library.class) {
            List<Episode> q = queue(), add = new ArrayList<>();
            java.util.Set<String> urls = new java.util.HashSet<>();
            for (Episode e : l) if (urls.add(e.audioUrl)) add.add(e.brief());
            for (int i = q.size() - 1; i >= 0; i--) if (urls.contains(q.get(i).audioUrl)) q.remove(i);
            q.addAll(next ? 0 : q.size(), add);
            setQueue(q);
        }
    }

    void dequeue(String audioUrl) {
        synchronized (Library.class) {
            List<Episode> q = queue();
            if (!has(q, audioUrl)) return;
            for (int i = q.size() - 1; i >= 0; i--) if (q.get(i).audioUrl.equals(audioUrl)) q.remove(i);
            setQueue(q);
        }
    }

    /** By address, because the screen may leave out episodes that are hidden just now. */
    void move(String what, String beside, boolean after) {
        synchronized (Library.class) {
            List<Episode> q = queue();
            Episode e = null;
            for (int i = q.size() - 1; i >= 0; i--) if (q.get(i).audioUrl.equals(what)) e = q.remove(i);
            if (e == null) return;
            int at = q.size();
            for (int i = 0; i < q.size(); i++) if (q.get(i).audioUrl.equals(beside)) at = after ? i + 1 : i;
            q.add(at, e);
            setQueue(q);
        }
    }

    /** A publisher moved its audio: the lists follow it to the new address. */
    void renamed(java.util.Map<String, String> to) {
        synchronized (Library.class) {
            List<String> lists = new ArrayList<>(java.util.Arrays.asList("queue", "saved", "history", "nextup"));
            for (String[] l : playlists()) lists.add("pl:" + l[0]);
            for (String k : lists) {
                List<Episode> l = readList(k);
                boolean any = false;
                for (Episode e : l) { String n = to.get(e.audioUrl); if (n != null) { e.audioUrl = n; any = true; } }
                if (any) writeList(k, l);
            }
            for (String was : dropped()) if (to.containsKey(was)) { setDropped(was, false); setDropped(to.get(was), true); }
        }
    }

    /** Downloads that couldn't be renamed at once, because they were playing or still coming in: old address to new. */
    java.util.Map<String, String> moving() {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, ?> e : p.getAll().entrySet()) if (e.getKey().startsWith("mv:") && e.getValue() instanceof String) m.put(e.getKey().substring(3), (String) e.getValue());
        return m;
    }

    void setMoving(String was, String isOrNull) { if (isOrNull == null) p.edit().remove("mv:" + was).apply(); else p.edit().putString("mv:" + was, isOrNull).apply(); }

    /** How often a failed download was tried again. */
    int tries(String audioUrl) { return p.getInt("try:" + audioUrl, 0); }
    void setTries(String audioUrl, int n) { if (n == 0) p.edit().remove("try:" + audioUrl).apply(); else p.edit().putInt("try:" + audioUrl, n).apply(); }

    /** One finished download goes by another address now. */
    void renameDownload(String was, String is) {
        synchronized (Library.class) {
            List<Episode> l = readList("downloads");
            if (has(l, is)) return;
            for (Episode e : l) if (e.audioUrl.equals(was)) e.audioUrl = is;
            writeList("downloads", l);
        }
    }

    /** Drops a blocked show's episodes from Up Next and Saved. */
    void forget(String key) {
        synchronized (Library.class) {
            List<String> lists = new ArrayList<>(java.util.Arrays.asList("queue", "saved"));
            for (String[] l : playlists()) lists.add("pl:" + l[0]);
            for (String list : lists) {
                List<Episode> l = readList(list);
                boolean gone = false;
                for (int i = l.size() - 1; i >= 0; i--) if (Store.key(l.get(i).feedUrl).equals(key)) { l.remove(i); gone = true; }
                if (gone) writeList(list, l);
            }
        }
    }

    // ---- small sets of choices ----
    private java.util.Set<String> set(String key) { return new java.util.HashSet<>(p.getStringSet(key, new java.util.HashSet<String>())); }

    private void toggle(String key, String what, boolean on) {
        synchronized (Library.class) {
            java.util.Set<String> s = set(key);
            if (on ? !s.add(what) : !s.remove(what)) return;
            p.edit().putStringSet(key, s).apply();
            version++;
        }
    }

    /** Unfinished episodes taken off Continue listening, by address; playing one brings it back. */
    java.util.Set<String> dropped() { return set("dropped"); }
    void setDropped(String audioUrl, boolean on) { toggle("dropped", audioUrl, on); }
    /** Shows not to suggest, and shows kept at the top of the Library, by key. */
    java.util.Set<String> notFor() { return set("notFor"); }
    void setNotFor(Show s, boolean on) { toggle("notFor", s.key(), on); }
    java.util.Set<String> pinned() { return set("pinned"); }
    void setPinned(Show s, boolean on) { toggle("pinned", s.key(), on); }

    // ---- playlists ----
    /** {id, name} of each, oldest first. */
    List<String[]> playlists() {
        List<String[]> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("playlists", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(new String[]{a.getJSONObject(i).getString("id"), a.getJSONObject(i).getString("n")});
        } catch (Exception ignored) {
        }
        return out;
    }

    private void setPlaylists(List<String[]> l) {
        JSONArray a = new JSONArray();
        try {
            for (String[] x : l) a.put(new JSONObject().put("id", x[0]).put("n", x[1]));
        } catch (org.json.JSONException ignored) {
        }
        p.edit().putString("playlists", a.toString()).apply();
        version++;
    }

    String playlistName(String id) {
        for (String[] l : playlists()) if (l[0].equals(id)) return l[1];
        return null;
    }

    String newPlaylist(String name) {
        List<String[]> l = playlists();
        String id = Long.toString(System.currentTimeMillis(), 36) + "-" + l.size();
        l.add(new String[]{id, name});
        setPlaylists(l);
        return id;
    }

    void renamePlaylist(String id, String name) {
        List<String[]> l = playlists();
        for (String[] x : l) if (x[0].equals(id)) x[1] = name;
        setPlaylists(l);
    }

    void deletePlaylist(String id) {
        List<String[]> l = playlists();
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i)[0].equals(id)) l.remove(i);
        setPlaylists(l);
        writeList("pl:" + id, new ArrayList<Episode>());
    }

    /** Puts a deleted playlist back. */
    void restorePlaylist(String[] what, List<Episode> eps) {
        List<String[]> l = playlists();
        l.add(what);
        setPlaylists(l);
        writeList("pl:" + what[0], eps);
    }

    List<Episode> playlist(String id) { return readList("pl:" + id); }
    void setPlaylist(String id, List<Episode> l) { synchronized (Library.class) { writeList("pl:" + id, l); } }

    /** False if it was there already. */
    boolean addToPlaylist(String id, Episode e) {
        synchronized (Library.class) {
            List<Episode> l = playlist(id);
            if (has(l, e.audioUrl)) return false;
            l.add(e.brief());
            writeList("pl:" + id, l);
            return true;
        }
    }

    // ---- history, saved episodes, new episodes from followed shows ----
    List<Episode> history() { synchronized (Library.class) { return readList("history"); } }

    void addHistory(Episode e) {
        synchronized (Library.class) {
            List<Episode> h = history();
            for (int i = h.size() - 1; i >= 0; i--) if (h.get(i).audioUrl.equals(e.audioUrl)) h.remove(i);
            Episode b = e.brief();
            b.heardAt = System.currentTimeMillis();
            h.add(0, b);
            Store store = new Store(app);
            for (int i = h.size() - 1; i > 0 && h.size() > 150; i--) if (store.played(h.get(i).audioUrl)) h.remove(i);        // unfinished ones stay longest
            while (h.size() > 250) h.remove(h.size() - 1);
            writeList("history", h);
        }
    }

    /** Adds what was heard elsewhere, each at its own time. */
    void joinHistory(List<Episode> add) {
        synchronized (Library.class) {
            List<Episode> h = history();
            java.util.Set<String> have = new java.util.HashSet<>();
            for (Episode e : h) have.add(e.audioUrl);
            for (Episode e : add) if (have.add(e.audioUrl)) h.add(e.brief());
            java.util.Collections.sort(h, (a, b) -> Long.compare(b.heardAt, a.heardAt));
            Store store = new Store(app);
            for (int i = h.size() - 1; i > 0 && h.size() > 150; i--) if (store.played(h.get(i).audioUrl)) h.remove(i);        // as in addHistory
            while (h.size() > 250) h.remove(h.size() - 1);
            writeList("history", h);
        }
    }

    /** Adds to the end of a list what isn't in it yet, with a single write. */
    void join(String key, List<Episode> add) {
        synchronized (Library.class) {
            List<Episode> l = readList(key);
            java.util.Set<String> have = new java.util.HashSet<>();
            for (Episode e : l) have.add(e.audioUrl);
            boolean any = false;
            for (Episode e : add) if (have.add(e.audioUrl)) { l.add(e.brief()); any = true; }
            if (any) writeList(key, l);
        }
    }

    void setHistory(List<Episode> h) { synchronized (Library.class) { writeList("history", h); } }

    void clearHistory() { synchronized (Library.class) { writeList("history", new ArrayList<Episode>()); } }

    void removeHistory(String audioUrl) {
        synchronized (Library.class) {
            List<Episode> h = history();
            for (int i = h.size() - 1; i >= 0; i--) if (h.get(i).audioUrl.equals(audioUrl)) h.remove(i);
            writeList("history", h);
        }
    }

    /** For shows that go in order: what comes after the episode just finished. One a show, newest first. */
    List<Episode> nextUp() { synchronized (Library.class) { return readList("nextup"); } }

    void setNextUp(String feed, Episode eOrNull) {
        synchronized (Library.class) {
            List<Episode> l = nextUp();
            boolean any = false;
            for (int i = l.size() - 1; i >= 0; i--) if (Store.key(l.get(i).feedUrl).equals(Store.key(feed))) { l.remove(i); any = true; }
            if (eOrNull != null) {
                Episode b = eOrNull.brief();
                b.heardAt = System.currentTimeMillis();
                l.add(0, b);
                while (l.size() > 10) l.remove(l.size() - 1);
            }
            if (any || eOrNull != null) writeList("nextup", l);
        }
    }

    List<Episode> saved() { synchronized (Library.class) { return readList("saved"); } }

    boolean isSaved(String audioUrl) { synchronized (Library.class) { return has(saved(), audioUrl); } }

    void setSaved(Episode e, boolean on) {
        synchronized (Library.class) {
            List<Episode> s = saved();
            for (int i = s.size() - 1; i >= 0; i--) if (s.get(i).audioUrl.equals(e.audioUrl)) s.remove(i);
            if (on) s.add(0, e.brief());
            writeList("saved", s);
        }
    }

    /** Puts one back where it was. */
    void setSavedList(List<Episode> before, Episode e) {
        synchronized (Library.class) {
            List<Episode> s = saved();
            if (has(s, e.audioUrl)) return;
            int at = 0;
            for (int i = 0; i < before.size(); i++) if (before.get(i).audioUrl.equals(e.audioUrl)) at = i;
            s.add(Math.min(at, s.size()), e.brief());
            writeList("saved", s);
        }
    }

    /** Newest episodes of followed shows, newest first. Filled by Feeds. */
    List<Episode> latest() { synchronized (Library.class) { return readList("latest"); } }

    void setLatest(List<Episode> l) { synchronized (Library.class) { writeList("latest", l); } }

    /** New episodes found while the app was open, which nobody was told about and which weren't on the screen either. */
    List<Episode> untold() { synchronized (Library.class) { return readList("untold"); } }

    void setUntold(List<Episode> l) { synchronized (Library.class) { if (!l.isEmpty() || p.contains("untold")) writeList("untold", l); } }

    /** Date of the newest episode already known for a followed show, 0 if never checked. */
    long newestSeen(String feed) { return p.getLong(k(feed, "seen"), 0); }
    void setNewestSeen(String feed, long t) { p.edit().putLong(k(feed, "seen"), t).apply(); }

    /** Episodes dated in the future are announced once, by address. True the first time. */
    boolean announce(String audioUrl) {
        synchronized (Library.class) {
            java.util.Set<String> s = new java.util.HashSet<>(p.getStringSet("ahead", new java.util.HashSet<String>()));
            if (!s.add(audioUrl)) return false;
            p.edit().putStringSet("ahead", s).apply();
            return true;
        }
    }

    /** Was this one announced ahead of its date? True once. */
    boolean announced(String audioUrl) {
        synchronized (Library.class) {
            java.util.Set<String> s = set("ahead");
            if (!s.remove(audioUrl)) return false;
            p.edit().putStringSet("ahead", s).apply();
            return true;
        }
    }

    long lastFeedCheck() { return p.getLong("feedCheck", 0); }
    void setLastFeedCheck(long t) { p.edit().putLong("feedCheck", t).apply(); }

    // ---- listening time, per day and per show ----
    private static String day(long t) { return new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(new java.util.Date(t)); }

    void addListening(int seconds, String feed) {
        String d = day(System.currentTimeMillis()), k = "listen:" + d, s = "show:" + d.substring(0, 6) + ":" + Store.key(feed);
        stats.edit().putInt(k, listened(d) + seconds).putInt(s, stats.getInt(s, 0) + seconds).apply();
    }

    private int listened(String day) { return stats.getInt("listen:" + day, p.getInt("listen:" + day, 0)); }

    /** Seconds listened on each of the last days, oldest first. */
    int[] listening(int days) {
        int[] out = new int[days];
        java.util.Calendar c = java.util.Calendar.getInstance();
        for (int i = days - 1; i >= 0; i--) { out[i] = listened(day(c.getTimeInMillis())); c.add(java.util.Calendar.DAY_OF_YEAR, -1); }
        return out;
    }

    int[] listeningWeek() { return listening(7); }

    /** Seconds per show key this month. */
    java.util.Map<String, Integer> monthByShow() {
        String pre = "show:" + day(System.currentTimeMillis()).substring(0, 6) + ":";
        java.util.Map<String, Integer> out = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, ?> e : stats.getAll().entrySet()) if (e.getKey().startsWith(pre) && e.getValue() instanceof Integer) out.put(e.getKey().substring(pre.length()), (Integer) e.getValue());
        return out;
    }

    void finishedOne() { String k = "done:" + day(System.currentTimeMillis()).substring(0, 6); stats.edit().putInt(k, stats.getInt(k, 0) + 1).apply(); }
    int finishedThisMonth() { return stats.getInt("done:" + day(System.currentTimeMillis()).substring(0, 6), 0); }

    // ---- recent searches ----
    List<String> searches() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("searches", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) {
        }
        return out;
    }

    void addSearch(String q) {
        List<String> s = searches();
        for (int i = s.size() - 1; i >= 0; i--) if (s.get(i).equalsIgnoreCase(q)) s.remove(i);
        s.add(0, q);
        while (s.size() > 8) s.remove(s.size() - 1);
        p.edit().putString("searches", new JSONArray(s).toString()).apply();
    }

    void removeSearch(String q) {
        List<String> s = searches();
        s.remove(q);
        p.edit().putString("searches", new JSONArray(s).toString()).apply();
    }

    void setSearches(List<String> l) { p.edit().putString("searches", new JSONArray(l).toString()).apply(); }

    void clearSearches() { p.edit().remove("searches").apply(); }

    // ---- downloads (metadata; files handled by Downloads) ----
    List<Episode> downloads() { synchronized (Library.class) { return readList("downloads"); } }

    void addDownload(Episode e) {
        synchronized (Library.class) {
            List<Episode> d = downloads();
            for (Episode x : d) if (x.audioUrl.equals(e.audioUrl)) return;
            d.add(0, e.brief());
            writeList("downloads", d);
        }
    }

    void addDownloads(List<Episode> l) {
        synchronized (Library.class) {
            List<Episode> d = downloads();
            for (Episode e : l) if (!has(d, e.audioUrl)) d.add(e.brief());
            writeList("downloads", d);
        }
    }

    /** Adds them all at once, marked as still to be handed to the system. */
    void askFor(List<Episode> l, long mark) {
        SharedPreferences.Editor ed = p.edit();
        for (Episode e : l) ed.putLong("dl:" + e.audioUrl, mark);
        ed.commit();
        addDownloads(l);
    }

    void removeDownloads(java.util.Collection<String> urls) {
        synchronized (Library.class) {
            List<Episode> d = downloads();
            for (int i = d.size() - 1; i >= 0; i--) if (urls.contains(d.get(i).audioUrl)) d.remove(i);
            writeList("downloads", d);
        }
    }

    void removeDownload(String audioUrl) {
        synchronized (Library.class) {
            List<Episode> d = downloads();
            for (int i = d.size() - 1; i >= 0; i--) if (d.get(i).audioUrl.equals(audioUrl)) d.remove(i);
            writeList("downloads", d);
        }
    }

    long downloadId(String audioUrl) { return p.getLong("dl:" + audioUrl, -1); }

    boolean isDownload(String audioUrl) { return has(readList("downloads"), audioUrl); }

    void setDownloadId(String audioUrl, long id) {
        if (id < 0) p.edit().remove("dl:" + audioUrl).apply();
        else p.edit().putLong("dl:" + audioUrl, id).apply();
    }

    // ---- global settings ----
    int skipBackSec() { return p.getInt("skipBack", 15); }
    void setSkipBackSec(int s) { p.edit().putInt("skipBack", s).apply(); }
    int skipFwdSec() { return p.getInt("skipFwd", 30); }
    void setSkipFwdSec(int s) { p.edit().putInt("skipFwd", s).apply(); }
    float defaultSpeed() { return p.getFloat("speed", 1f); }
    void setDefaultSpeed(float s) { p.edit().putFloat("speed", s).apply(); }
    boolean stepBack() { return p.getBoolean("stepBack", true); }
    void setStepBack(boolean b) { p.edit().putBoolean("stepBack", b).apply(); }

    /** Where an import from Pocket Casts got to: which file it was, and the shows that came over. */
    java.util.Set<String> imported(int file) { return p.getInt("importFile", 0) == file ? new java.util.HashSet<>(p.getStringSet("importDone", new java.util.HashSet<String>())) : new java.util.HashSet<String>(); }
    void setImported(int file, java.util.Set<String> shows) { p.edit().putInt("importFile", file).putStringSet("importDone", shows).apply(); }

    boolean trimSilence() { return p.getBoolean("trimSilence", false); }
    void setTrimSilence(boolean b) { p.edit().putBoolean("trimSilence", b).apply(); }
    boolean boost() { return p.getBoolean("boost", false); }
    void setBoost(boolean b) { p.edit().putBoolean("boost", b).apply(); }
    boolean autoPlayNext() { return p.getBoolean("autoNext", true); }
    void setAutoPlayNext(boolean b) { p.edit().putBoolean("autoNext", b).apply(); }
    boolean keepPlaying() { return p.getBoolean("keepPlaying", true); }
    void setKeepPlaying(boolean b) { p.edit().putBoolean("keepPlaying", b).apply(); }
    /** A headset's or car's Next button: next episode, or skip ahead. */
    boolean nextButtonSkips() { return p.getBoolean("nextSkips", true); }
    void setNextButtonSkips(boolean b) { p.edit().putBoolean("nextSkips", b).apply(); }
    /** Hours between background checks for new episodes. */
    int checkHours() { return p.getInt("checkHours", 4); }
    void setCheckHours(int h) { p.edit().putInt("checkHours", h).apply(); }
    /** Above 0 while an import from Pocket Casts isn't finished: how many more times to say so if it was cut off. Saved at once, because the app may be stopped. */
    int importLeft() { return p.getInt("importLeft", 0); }
    @android.annotation.SuppressLint("ApplySharedPref")
    void setImportLeft(int n) { if (n == 0) p.edit().remove("importLeft").commit(); else p.edit().putInt("importLeft", n).commit(); }
    boolean welcomed() { return p.getBoolean("welcomed", false); }
    void setWelcomed() { p.edit().putBoolean("welcomed", true).apply(); }
    boolean wifiOnly() { return p.getBoolean("wifiOnly", true); }
    void setWifiOnly(boolean b) { p.edit().putBoolean("wifiOnly", b).apply(); }
    boolean streamMobile() { return p.getBoolean("streamMobile", true); }
    void setStreamMobile(boolean b) { p.edit().putBoolean("streamMobile", b).apply(); }
    boolean hidePlayed() { return p.getBoolean("hidePlayed", false); }
    void setHidePlayed(boolean b) { p.edit().putBoolean("hidePlayed", b).apply(); }
    boolean deleteWhenPlayed() { return p.getBoolean("autoDelete", true); }
    void setDeleteWhenPlayed(boolean b) { p.edit().putBoolean("autoDelete", b).apply(); }

    boolean newEpisodeAlerts() { return p.getBoolean("alerts", true); }
    void setNewEpisodeAlerts(boolean b) { p.edit().putBoolean("alerts", b).apply(); }
    int savedSort() { return p.getInt("savedSort", 0); }
    void setSavedSort(int s) { p.edit().putInt("savedSort", s).apply(); }
    boolean downloadQueue() { return p.getBoolean("dlQueue", false); }
    void setDownloadQueue(boolean on) { p.edit().putBoolean("dlQueue", on).apply(); }
    boolean downloadSaved() { return p.getBoolean("dlSaved", false); }
    void setDownloadSaved(boolean b) { p.edit().putBoolean("dlSaved", b).apply(); }
    /** After a restore: read everything again. */
    static void reload() { synchronized (CACHE) { CACHE.clear(); } version++; }
    boolean libraryGrid() { return p.getBoolean("libGrid", false); }
    void setLibraryGrid(boolean b) { p.edit().putBoolean("libGrid", b).apply(); }
    int librarySort() { return p.getInt("libSort", 0); }
    void setLibrarySort(int s) { p.edit().putInt("libSort", s).apply(); }

    // ---- per-show settings ----
    boolean oldestFirst(String feed) { return p.getBoolean(k(feed, "oldest"), p.getBoolean(k(feed, "serial"), false)); }
    /** The feed says its episodes belong in order, so it starts oldest first until the listener chooses. */
    void setSerial(String feed, boolean b) { if (p.getBoolean(k(feed, "serial"), false) != b) p.edit().putBoolean(k(feed, "serial"), b).apply(); }
    void setOldestFirst(String feed, boolean b) { p.edit().putBoolean(k(feed, "oldest"), b).apply(); }
    /** Per-show settings of shows whose feed got another address, old key to new. */
    void moved(java.util.Map<String, String> to, java.util.Map<String, Show> there) {
        synchronized (Library.class) {
            List<String> lists = new ArrayList<>(java.util.Arrays.asList("queue", "saved", "history", "downloads", "nextup", "latest", "untold"));
            for (String[] l : playlists()) lists.add("pl:" + l[0]);
            for (String key : lists) {
                List<Episode> l = readList(key);
                boolean any = false;
                for (int i = 0; i < l.size(); i++) {
                    Show s = there.get(Store.key(l.get(i).feedUrl));
                    if (s == null) continue;
                    Episode e = Episode.fromJson(l.get(i).toJson());          // others may be reading the one in the list
                    e.feedUrl = s.feedUrl;
                    l.set(i, e);
                    any = true;
                }
                if (any) writeList(key, l);
            }
            for (String key : new String[]{"pinned", "notFor"}) {
                java.util.Set<String> in = new java.util.HashSet<>(set(key));
                boolean any = false;
                for (java.util.Map.Entry<String, String> m : to.entrySet()) if (in.remove(m.getKey())) { in.add(m.getValue()); any = true; }
                if (any) p.edit().putStringSet(key, in).apply();
            }
        }
        android.content.SharedPreferences.Editor ed = p.edit();
        for (java.util.Map.Entry<String, ?> x : p.getAll().entrySet()) {
            if (!x.getKey().startsWith("show:")) continue;
            int end = x.getKey().lastIndexOf(':');
            String n = end <= 5 ? null : to.get(x.getKey().substring(5, end));
            if (n == null) continue;
            String k = "show:" + n + x.getKey().substring(end);
            if (p.contains(k)) continue;
            Object v = x.getValue();
            if (v instanceof Float) ed.putFloat(k, (Float) v);
            else if (v instanceof Integer) ed.putInt(k, (Integer) v);
            else if (v instanceof Boolean) ed.putBoolean(k, (Boolean) v);
            else if (v instanceof Long) ed.putLong(k, (Long) v);
            else if (v instanceof String) ed.putString(k, (String) v);
        }
        ed.apply();
    }

    private String k(String feed, String what) { return "show:" + Store.key(feed) + ":" + what; }
    /** 0 means "use the default speed". */
    float showSpeed(String feed) { return p.getFloat(k(feed, "speed"), 0f); }
    void setShowSpeed(String feed, float s) { p.edit().putFloat(k(feed, "speed"), s).apply(); }
    /** Boost and trimming as last chosen for this show, or else as in Settings. */
    boolean boost(String feed) { return p.getBoolean(k(feed, "boost"), boost()); }
    void setBoost(String feed, boolean b) { own(k(feed, "boost"), b, boost()); }
    boolean trimSilence(String feed) { return p.getBoolean(k(feed, "trim"), trimSilence()); }
    void setTrimSilence(String feed, boolean b) { own(k(feed, "trim"), b, trimSilence()); }
    /** Only what differs is the show's own: back to the same, it follows Settings again. */
    private void own(String key, boolean b, boolean usual) { if (b == usual) p.edit().remove(key).apply(); else p.edit().putBoolean(key, b).apply(); }
    int introSec(String feed) { return p.getInt(k(feed, "intro"), 0); }
    void setIntroSec(String feed, int s) { p.edit().putInt(k(feed, "intro"), s).apply(); }
    int outroSec(String feed) { return p.getInt(k(feed, "outro"), 0); }
    void setOutroSec(String feed, int s) { p.edit().putInt(k(feed, "outro"), s).apply(); }
    boolean autoDownload(String feed) { return p.getBoolean(k(feed, "autodl"), autoDownloadAll()); }
    /** For every followed show that has no choice of its own. */
    boolean autoDownloadAll() { return p.getBoolean("autodlAll", false); }
    void setAutoDownloadAll(boolean on) { p.edit().putBoolean("autodlAll", on).apply(); }
    void setAutoDownload(String feed, boolean b) { p.edit().putBoolean(k(feed, "autodl"), b).apply(); }
    /** Newest downloads to keep for a show, 0 = all. */
    int keepNewest(String feed) { return p.getInt(k(feed, "keep"), autoDownloadAll() ? 3 : 0); }
    void setKeepNewest(String feed, int n) { p.edit().putInt(k(feed, "keep"), n).apply(); }
    /** Put new episodes in Up Next by themselves: 0 no, 1 first, 2 last. */
    int autoQueue(String feed) { return p.getInt(k(feed, "autoq"), 0); }
    void setAutoQueue(String feed, int n) { p.edit().putInt(k(feed, "autoq"), n).apply(); }
    boolean alertsFor(String feed) { return p.getBoolean(k(feed, "alerts"), true); }
    void setAlertsFor(String feed, boolean b) { p.edit().putBoolean(k(feed, "alerts"), b).apply(); }
    long lastAutoDownload() { return p.getLong("lastAutoDl", 0); }
    void setLastAutoDownload(long t) { p.edit().putLong("lastAutoDl", t).apply(); }

    float speedFor(String feed) {
        float s = showSpeed(feed);
        return s > 0 ? s : defaultSpeed();
    }
}
