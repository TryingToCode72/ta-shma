package app.kosherpods;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Persistent state. The allowed list is the union of:
 *  - the shared list downloaded from the web (Config.ALLOWLIST_URL), and
 *  - shows approved on this phone (PIN-guarded),
 * minus shows blocked on this phone. "My shows" is the subset the user follows.
 * Also holds the PIN and per-episode playback progress.
 */
public class Store {
    private static final String PREFS = "kosherpods";
    private static final String KEY_LOCAL = "allowlist";
    private static final String KEY_PIN = "pin_hash";
    private static final String KEY_MINE = "mine";
    private static final String KEY_HIDDEN = "hidden";
    private static final String KEY_LAST_SYNC = "last_sync";
    private static final String KEY_LIST_UPDATED = "list_updated";
    static final String REMOTE_FILE = "allowlist.json";

    private static List<Show> remoteCache;

    private final Context app;
    private final SharedPreferences prefs;
    private final SharedPreferences progress;

    public Store(Context c) {
        app = c.getApplicationContext();
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        progress = app.getSharedPreferences(PREFS + "_progress", Context.MODE_PRIVATE);
    }

    /** Canonical form used for allowlist comparisons. */
    public static String normalize(String url) {
        if (url == null) return "";
        String u = url.trim();
        if (u.startsWith("feed://")) u = "https://" + u.substring(7);
        if (u.startsWith("itpc://") || u.startsWith("pcast://")) u = "https://" + u.substring(u.indexOf("://") + 3);
        if (!u.contains("://")) u = "https://" + u;
        return u;
    }

    static String key(String url) {
        String u = normalize(url);
        u = u.substring(u.indexOf("://") + 3);
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        int slash = u.indexOf('/');
        String host = (slash < 0 ? u : u.substring(0, slash)).toLowerCase(Locale.ROOT);
        if (host.endsWith(":443")) host = host.substring(0, host.length() - 4);
        if (host.startsWith("www.")) host = host.substring(4);
        return slash < 0 ? host : host + u.substring(slash);
    }

    // ---- lists ----
    private static List<Show> parseList(String json) {
        List<Show> out = new ArrayList<>();
        try {
            JSONArray a;
            String t = json.trim();
            if (t.startsWith("{")) a = new JSONObject(t).optJSONArray("shows");
            else a = new JSONArray(t);
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Show s = new Show(o.optString("url", o.optString("feedUrl")), o.optString("title"),
                        o.optString("author"), o.optString("image"));
                s.prevetted = o.optBoolean("prevetted", o.optString("source").startsWith("24six"));
                if (!s.feedUrl.isEmpty()) out.add(s);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    private synchronized List<Show> remote() {
        if (remoteCache == null) {
            byte[] data = Net.readFile(new File(app.getFilesDir(), REMOTE_FILE));
            remoteCache = data == null ? new ArrayList<Show>() : parseList(new String(data, java.nio.charset.Charset.forName("UTF-8")));
        }
        return remoteCache;
    }

    /** Called after a successful download. */
    synchronized void setRemote(byte[] json, String updated) {
        Net.writeFile(new File(app.getFilesDir(), REMOTE_FILE), json);
        remoteCache = null;
        prefs.edit().putLong(KEY_LAST_SYNC, System.currentTimeMillis()).putString(KEY_LIST_UPDATED, updated).apply();
    }

    static List<Show> parseRemote(byte[] json) {
        return parseList(new String(json, java.nio.charset.Charset.forName("UTF-8")));
    }

    long lastSync() { return prefs.getLong(KEY_LAST_SYNC, 0); }

    String listUpdated() { return prefs.getString(KEY_LIST_UPDATED, ""); }

    private List<Show> local() {
        return parseList(prefs.getString(KEY_LOCAL, "[]"));
    }

    private void saveLocal(List<Show> list) {
        JSONArray a = new JSONArray();
        try {
            for (Show s : list) a.put(s.toJson());
        } catch (JSONException ignored) {
        }
        prefs.edit().putString(KEY_LOCAL, a.toString()).apply();
    }

    private Set<String> set(String k) { return new HashSet<>(prefs.getStringSet(k, new HashSet<String>())); }

    private void putSet(String k, Set<String> v) { prefs.edit().putStringSet(k, v).apply(); }

    /** Every allowed show, sorted by title. */
    public synchronized List<Show> shows() {
        Set<String> hidden = set(KEY_HIDDEN);
        Map<String, Show> byKey = new HashMap<>();
        for (Show s : remote()) if (!hidden.contains(key(s.feedUrl))) byKey.put(key(s.feedUrl), s);
        for (Show s : local()) if (!hidden.contains(key(s.feedUrl))) byKey.put(key(s.feedUrl), s);
        List<Show> out = new ArrayList<>(byKey.values());
        Collections.sort(out, new Comparator<Show>() {
            @Override public int compare(Show a, Show b) { return a.title.compareToIgnoreCase(b.title); }
        });
        return out;
    }

    /** Shows the user follows (and that are still allowed). */
    public synchronized List<Show> myShows() {
        Set<String> mine = set(KEY_MINE);
        List<Show> out = new ArrayList<>();
        for (Show s : shows()) if (mine.contains(key(s.feedUrl))) out.add(s);
        return out;
    }

    public synchronized boolean isMine(String feedUrl) { return set(KEY_MINE).contains(key(feedUrl)); }

    public synchronized void setMine(String feedUrl, boolean mine) {
        Set<String> s = set(KEY_MINE);
        if (mine) s.add(key(feedUrl)); else s.remove(key(feedUrl));
        putSet(KEY_MINE, s);
    }

    public synchronized boolean isAllowed(String feedUrl) { return find(feedUrl) != null; }

    public synchronized Show find(String feedUrl) {
        if (feedUrl == null) return null;
        String k = key(feedUrl);
        if (set(KEY_HIDDEN).contains(k)) return null;
        for (Show s : local()) if (key(s.feedUrl).equals(k)) return s;
        for (Show s : remote()) if (key(s.feedUrl).equals(k)) return s;
        return null;
    }

    /** Approves a show on this phone and follows it. Returns false if it was already allowed. */
    public synchronized boolean add(Show show) {
        String k = key(show.feedUrl);
        Set<String> hidden = set(KEY_HIDDEN);
        boolean wasHidden = hidden.remove(k);
        putSet(KEY_HIDDEN, hidden);
        setMine(show.feedUrl, true);
        if (!wasHidden && find(show.feedUrl) != null) return false;
        List<Show> list = local();
        for (Show s : list) if (key(s.feedUrl).equals(k)) return true;
        list.add(show);
        saveLocal(list);
        return true;
    }

    /** Refreshes title/art for a show approved on this phone. Never adds. */
    public synchronized void updateMeta(String feedUrl, String title, String author, String image) {
        List<Show> list = local();
        String k = key(feedUrl);
        boolean changed = false;
        for (Show s : list) {
            if (key(s.feedUrl).equals(k)) {
                if (title != null && !title.isEmpty() && !title.equals(s.title)) { s.title = title; changed = true; }
                if (author != null && !author.isEmpty() && !author.equals(s.author)) { s.author = author; changed = true; }
                if (image != null && !image.isEmpty() && !image.equals(s.imageUrl)) { s.imageUrl = image; changed = true; }
            }
        }
        if (changed) saveLocal(list);
    }

    /** Blocks a show on this phone, whichever list it came from. */
    public synchronized void remove(String feedUrl) {
        String k = key(feedUrl);
        List<Show> out = new ArrayList<>();
        for (Show s : local()) if (!key(s.feedUrl).equals(k)) out.add(s);
        saveLocal(out);
        Set<String> hidden = set(KEY_HIDDEN);
        hidden.add(k);
        putSet(KEY_HIDDEN, hidden);
        setMine(feedUrl, false);
    }

    // ---- PIN ----
    public boolean hasPin() { return prefs.contains(KEY_PIN); }

    public boolean checkPin(String pin) {
        return hasPin() && hash(pin).equals(prefs.getString(KEY_PIN, ""));
    }

    public void setPin(String pin) {
        if (pin == null || pin.isEmpty()) prefs.edit().remove(KEY_PIN).apply();
        else prefs.edit().putString(KEY_PIN, hash(pin)).apply();
    }

    private static String hash(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(("kosherpods:" + s).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return s;
        }
    }

    // ---- progress ----
    public int position(String audioUrl) { return progress.getInt("p:" + audioUrl, 0); }

    public void setPosition(String audioUrl, int ms) { progress.edit().putInt("p:" + audioUrl, ms).apply(); }

    public boolean played(String audioUrl) { return progress.getBoolean("done:" + audioUrl, false); }

    public void setPlayed(String audioUrl, boolean done) {
        SharedPreferences.Editor e = progress.edit().putBoolean("done:" + audioUrl, done);
        if (done) e.remove("p:" + audioUrl);
        e.apply();
    }
}
