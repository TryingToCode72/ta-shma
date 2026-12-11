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
    private List<Episode> readList(String key) {
        List<Episode> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Episode.fromJson(a.getJSONObject(i)));
        } catch (Exception ignored) {
        }
        return out;
    }

    private void writeList(String key, List<Episode> list) {
        JSONArray a = new JSONArray();
        for (Episode e : list) a.put(e.toJson());
        p.edit().putString(key, a.toString()).apply();
    }

    synchronized List<Episode> queue() { return readList("queue"); }

    synchronized void setQueue(List<Episode> q) { writeList("queue", q); }

    synchronized boolean inQueue(String audioUrl) {
        for (Episode e : queue()) if (e.audioUrl.equals(audioUrl)) return true;
        return false;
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
    boolean wifiOnly() { return p.getBoolean("wifiOnly", true); }
    void setWifiOnly(boolean b) { p.edit().putBoolean("wifiOnly", b).apply(); }
    boolean hidePlayed() { return p.getBoolean("hidePlayed", false); }
    void setHidePlayed(boolean b) { p.edit().putBoolean("hidePlayed", b).apply(); }
    boolean deleteWhenPlayed() { return p.getBoolean("autoDelete", true); }
    void setDeleteWhenPlayed(boolean b) { p.edit().putBoolean("autoDelete", b).apply(); }

    // ---- per-show settings ----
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
    long lastAutoDownload() { return p.getLong("lastAutoDl", 0); }
    void setLastAutoDownload(long t) { p.edit().putLong("lastAutoDl", t).apply(); }

    float speedFor(String feed) {
        float s = showSpeed(feed);
        return s > 0 ? s : defaultSpeed();
    }
}
