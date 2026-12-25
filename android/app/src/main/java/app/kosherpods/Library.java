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

    Library(Context c) {
        p = c.getApplicationContext().getSharedPreferences("kosherpods_library", Context.MODE_PRIVATE);
    }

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
            JSONArray a = new JSONArray(p.getString(key, "[]"));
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
        p.edit().putString(key, a.toString()).apply();
    }

    synchronized List<Episode> queue() { return readList("queue"); }

    synchronized void setQueue(List<Episode> q) { writeList("queue", q); }

    synchronized boolean inQueue(String audioUrl) {
        return has(queue(), audioUrl);
    }

    /** Adds to the top (next) or the end. Moves it if already queued. */
    synchronized void enqueue(Episode e, boolean next) {
        List<Episode> q = queue();
        for (int i = q.size() - 1; i >= 0; i--) if (q.get(i).audioUrl.equals(e.audioUrl)) q.remove(i);
        if (next) q.add(0, e); else q.add(e);
        setQueue(q);
    }

    synchronized void dequeue(String audioUrl) {
        List<Episode> q = queue();
        for (int i = q.size() - 1; i >= 0; i--) if (q.get(i).audioUrl.equals(audioUrl)) q.remove(i);
        setQueue(q);
    }

    synchronized void move(int from, int to) {
        List<Episode> q = queue();
        if (from < 0 || from >= q.size() || to < 0 || to >= q.size()) return;
        q.add(to, q.remove(from));
        setQueue(q);
    }

    /** Takes the first queued episode off the queue, skipping the one just finished. */
    synchronized Episode popNext(String finishedUrl) {
        List<Episode> q = queue();
        for (int i = q.size() - 1; i >= 0; i--) if (q.get(i).audioUrl.equals(finishedUrl)) q.remove(i);
        Episode next = q.isEmpty() ? null : q.remove(0);
        setQueue(q);
        return next;
    }

    /** Drops a blocked show's episodes from Up Next and Saved. */
    synchronized void forget(String key) {
        for (String list : new String[]{"queue", "saved"}) {
            List<Episode> l = readList(list);
            boolean gone = false;
            for (int i = l.size() - 1; i >= 0; i--) if (Store.key(l.get(i).feedUrl).equals(key)) { l.remove(i); gone = true; }
            if (gone) writeList(list, l);
        }
    }

    // ---- history, saved episodes, new episodes from followed shows ----
    synchronized List<Episode> history() { return readList("history"); }

    synchronized void addHistory(Episode e) {
        List<Episode> h = history();
        for (int i = h.size() - 1; i >= 0; i--) if (h.get(i).audioUrl.equals(e.audioUrl)) h.remove(i);
        Episode b = e.brief();
        b.heardAt = System.currentTimeMillis();
        h.add(0, b);
        while (h.size() > 150) h.remove(h.size() - 1);
        writeList("history", h);
    }

    synchronized void setHistory(List<Episode> h) { writeList("history", h); }

    synchronized void clearHistory() { writeList("history", new ArrayList<Episode>()); }

    synchronized void removeHistory(String audioUrl) {
        List<Episode> h = history();
        for (int i = h.size() - 1; i >= 0; i--) if (h.get(i).audioUrl.equals(audioUrl)) h.remove(i);
        writeList("history", h);
    }

    synchronized List<Episode> saved() { return readList("saved"); }

    synchronized boolean isSaved(String audioUrl) { return has(saved(), audioUrl); }

    synchronized void setSaved(Episode e, boolean on) {
        List<Episode> s = saved();
        for (int i = s.size() - 1; i >= 0; i--) if (s.get(i).audioUrl.equals(e.audioUrl)) s.remove(i);
        if (on) s.add(0, e.brief());
        writeList("saved", s);
    }

    /** Newest episodes of followed shows, newest first. Filled by Feeds. */
    synchronized List<Episode> latest() { return readList("latest"); }

    synchronized void setLatest(List<Episode> l) { writeList("latest", l); }

    /** Date of the newest episode already known for a followed show, 0 if never checked. */
    long newestSeen(String feed) { return p.getLong(k(feed, "seen"), 0); }
    void setNewestSeen(String feed, long t) { p.edit().putLong(k(feed, "seen"), t).apply(); }

    long lastFeedCheck() { return p.getLong("feedCheck", 0); }
    void setLastFeedCheck(long t) { p.edit().putLong("feedCheck", t).apply(); }

    // ---- listening time, per day ----
    private static String day(long t) { return new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(new java.util.Date(t)); }

    void addListening(int seconds) {
        String k = "listen:" + day(System.currentTimeMillis());
        p.edit().putInt(k, p.getInt(k, 0) + seconds).apply();
    }

    /** Seconds listened on each of the last 7 days, oldest first. */
    int[] listeningWeek() {
        int[] out = new int[7];
        long now = System.currentTimeMillis();
        for (int i = 0; i < 7; i++) out[i] = p.getInt("listen:" + day(now - (6 - i) * 86400000L), 0);
        return out;
    }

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

    void clearSearches() { p.edit().remove("searches").apply(); }

    // ---- downloads (metadata; files handled by Downloads) ----
    synchronized List<Episode> downloads() { return readList("downloads"); }

    synchronized void addDownload(Episode e) {
        List<Episode> d = downloads();
        for (Episode x : d) if (x.audioUrl.equals(e.audioUrl)) return;
        d.add(0, e);
        writeList("downloads", d);
    }

    synchronized void removeDownload(String audioUrl) {
        List<Episode> d = downloads();
        for (int i = d.size() - 1; i >= 0; i--) if (d.get(i).audioUrl.equals(audioUrl)) d.remove(i);
        writeList("downloads", d);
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
    boolean trimSilence() { return p.getBoolean("trimSilence", false); }
    void setTrimSilence(boolean b) { p.edit().putBoolean("trimSilence", b).apply(); }
    boolean boost() { return p.getBoolean("boost", false); }
    void setBoost(boolean b) { p.edit().putBoolean("boost", b).apply(); }
    boolean autoPlayNext() { return p.getBoolean("autoNext", true); }
    void setAutoPlayNext(boolean b) { p.edit().putBoolean("autoNext", b).apply(); }
    boolean keepPlaying() { return p.getBoolean("keepPlaying", true); }
    void setKeepPlaying(boolean b) { p.edit().putBoolean("keepPlaying", b).apply(); }
    boolean welcomed() { return p.getBoolean("welcomed", false); }
    void setWelcomed() { p.edit().putBoolean("welcomed", true).apply(); }
    boolean wifiOnly() { return p.getBoolean("wifiOnly", true); }
    void setWifiOnly(boolean b) { p.edit().putBoolean("wifiOnly", b).apply(); }
    boolean hidePlayed() { return p.getBoolean("hidePlayed", false); }
    void setHidePlayed(boolean b) { p.edit().putBoolean("hidePlayed", b).apply(); }
    boolean deleteWhenPlayed() { return p.getBoolean("autoDelete", true); }
    void setDeleteWhenPlayed(boolean b) { p.edit().putBoolean("autoDelete", b).apply(); }

    boolean newEpisodeAlerts() { return p.getBoolean("alerts", true); }
    void setNewEpisodeAlerts(boolean b) { p.edit().putBoolean("alerts", b).apply(); }
    boolean libraryGrid() { return p.getBoolean("libGrid", false); }
    void setLibraryGrid(boolean b) { p.edit().putBoolean("libGrid", b).apply(); }
    int librarySort() { return p.getInt("libSort", 0); }
    void setLibrarySort(int s) { p.edit().putInt("libSort", s).apply(); }

    // ---- per-show settings ----
    boolean oldestFirst(String feed) { return p.getBoolean(k(feed, "oldest"), false); }
    void setOldestFirst(String feed, boolean b) { p.edit().putBoolean(k(feed, "oldest"), b).apply(); }
    private String k(String feed, String what) { return "show:" + Store.key(feed) + ":" + what; }
    /** 0 means "use the default speed". */
    float showSpeed(String feed) { return p.getFloat(k(feed, "speed"), 0f); }
    void setShowSpeed(String feed, float s) { p.edit().putFloat(k(feed, "speed"), s).apply(); }
    int introSec(String feed) { return p.getInt(k(feed, "intro"), 0); }
    void setIntroSec(String feed, int s) { p.edit().putInt(k(feed, "intro"), s).apply(); }
    int outroSec(String feed) { return p.getInt(k(feed, "outro"), 0); }
    void setOutroSec(String feed, int s) { p.edit().putInt(k(feed, "outro"), s).apply(); }
    boolean autoDownload(String feed) { return p.getBoolean(k(feed, "autodl"), false); }
    void setAutoDownload(String feed, boolean b) { p.edit().putBoolean(k(feed, "autodl"), b).apply(); }
    /** Newest downloads to keep for a show, 0 = all. */
    int keepNewest(String feed) { return p.getInt(k(feed, "keep"), 0); }
    void setKeepNewest(String feed, int n) { p.edit().putInt(k(feed, "keep"), n).apply(); }
    boolean alertsFor(String feed) { return p.getBoolean(k(feed, "alerts"), true); }
    void setAlertsFor(String feed, boolean b) { p.edit().putBoolean(k(feed, "alerts"), b).apply(); }
    long lastAutoDownload() { return p.getLong("lastAutoDl", 0); }
    void setLastAutoDownload(long t) { p.edit().putLong("lastAutoDl", t).apply(); }

    float speedFor(String feed) {
        float s = showSpeed(feed);
        return s > 0 ? s : defaultSpeed();
    }
}
