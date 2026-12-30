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
    // Rebuilt only when something changes: the list has well over a thousand shows.
    private static List<Show> showsCache;
    private static Map<String, Show> byKeyCache;
    private static Set<String> mineCache;
    /** Goes up whenever lists or follows change, so screens know to redraw. */
    static int version;

    private static void changed() { synchronized (Store.class) { showsCache = null; byKeyCache = null; mineCache = null; version++; } }

    private final Context app;
    private final SharedPreferences prefs;
    private final SharedPreferences progress;
    /** Place in the episode playing now. A file of its own, because it is written every few seconds. */
    private final SharedPreferences place;

    public Store(Context c) {
        app = c.getApplicationContext();
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        progress = app.getSharedPreferences(PREFS + "_progress", Context.MODE_PRIVATE);
        place = app.getSharedPreferences(PREFS + "_place", Context.MODE_PRIVATE);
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
                Show s = Show.fromJson(a.getJSONObject(i));
                if (!s.feedUrl.isEmpty()) out.add(s);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    /** Has the list been read since the app started? Until then asking for it takes a moment. */
    static boolean ready() { return showsCache != null; }

    /** Blocking: reads the list and gets it ready for searching and suggestions. */
    void warm() { for (Show s : shows()) { s.folded(); s.foldedTitle(); s.foldedAuthor(); } }

    private List<Show> remote() {
        synchronized (Store.class) {
            if (remoteCache == null) {
                byte[] data = Net.readFile(new File(app.getFilesDir(), REMOTE_FILE));
                remoteCache = data == null ? new ArrayList<Show>() : parseList(new String(data, java.nio.charset.Charset.forName("UTF-8")));
            }
            return remoteCache;
        }
    }

    /**
     * A show whose feed moved to another address: the old one is gone from the list and one new entry has its name and host.
     * Follows, blocks, episodes in lists and the show's own settings go along.
     */
    private void moved(List<Show> was, List<Show> now) {
        Map<String, Show> old = new HashMap<>(), fresh = new HashMap<>();
        JSONObject lost = lost();
        for (Show s : was) old.put(s.key(), s);
        for (Show s : now) fresh.put(s.key(), s);
        Map<String, Show> byName = new HashMap<>();
        Set<String> twice = new HashSet<>();
        for (Show s : now) if (!old.containsKey(s.key()) && byName.put(name(s), s) != null) twice.add(name(s));
        Map<String, String> to = new HashMap<>();
        Set<String> gone = new HashSet<>();
        Set<String> mine = set(KEY_MINE), hidden = set(KEY_HIDDEN), barred = new HashSet<>();
        for (Show s : was) if (!fresh.containsKey(s.key())) {
            if (hidden.contains(s.key())) barred.add(name(s));
            if (!gone.add(name(s))) twice.add(name(s));                      // two of that name left: no telling which is which
            Show n = byName.get(name(s));
            if (n != null) to.put(s.key(), n.key());
        }
        for (Show s : was) if (to.containsKey(s.key()) && twice.contains(name(s))) to.remove(s.key());
        for (Show s : now) if (!old.containsKey(s.key()) && barred.contains(name(s))) hidden.add(s.key());           // a blocked show doesn't come back under a new address
        // gone in an earlier update, or followed on another phone under an address this one never had: they wait for a show of the same name
        Map<String, Show> unique = new HashMap<>();
        Set<String> several = new HashSet<>();
        for (Show s : now) if (unique.put(name(s), s) != null) several.add(name(s));
        List<String> waiting = new ArrayList<>();
        for (java.util.Iterator<String> it = lost.keys(); it.hasNext(); ) waiting.add(it.next());
        for (String k : waiting) {
            Show n = unique.get(lost.optString(k));
            if (fresh.containsKey(k)) { lost.remove(k); continue; }
            if (n == null) continue;
            if (hidden.contains(k)) { for (Show s : now) if (!old.containsKey(s.key()) && name(s).equals(lost.optString(k))) hidden.add(s.key()); }
            else if (!several.contains(lost.optString(k))) to.put(k, n.key());
            lost.remove(k);
        }
        for (Show s : was) if (!fresh.containsKey(s.key()) && !to.containsKey(s.key()) && (mine.contains(s.key()) || hidden.contains(s.key()))) try { lost.put(s.key(), name(s)); } catch (JSONException ignored) { }
        SharedPreferences.Editor ed = prefs.edit().putString("lost", lost.toString());
        for (Map.Entry<String, String> m : to.entrySet()) {
            if (mine.remove(m.getKey())) mine.add(m.getValue());
            ed.putString("moved:" + m.getKey(), m.getValue()).remove("moved:" + m.getValue());
        }
        ed.putStringSet(KEY_MINE, mine).putStringSet(KEY_HIDDEN, hidden).apply();
        Map<String, Show> there = new HashMap<>();
        for (Map.Entry<String, String> m : to.entrySet()) {
            there.put(m.getKey(), fresh.get(m.getValue()));
            EpisodeIndex.moved(app, m.getKey(), m.getValue());
        }
        new Library(app).moved(to, there);
    }

    private JSONObject lost() { try { return new JSONObject(prefs.getString("lost", "{}")); } catch (JSONException e) { return new JSONObject(); } }

    /** Names of the followed shows, by key: in a backup, for a phone whose list has them under another address. */
    JSONObject names() {
        JSONObject o = new JSONObject();
        for (Show s : myShows()) try { o.put(s.key(), name(s)); } catch (JSONException ignored) { }
        return o;
    }

    /** After restoring a backup with such names. */
    void adopt(JSONObject names) {
        synchronized (Store.class) {
            JSONObject lost = lost();
            Set<String> mine = set(KEY_MINE);
            for (java.util.Iterator<String> it = names.keys(); it.hasNext(); ) { String k = it.next(); if (mine.contains(k) && find("https://" + k) == null) try { lost.put(k, names.optString(k)); } catch (JSONException ignored) { } }
            prefs.edit().putString("lost", lost.toString()).apply();
            List<Show> now = remote();
            if (lost.length() > 0 && !now.isEmpty()) moved(now, now);
            changed();
        }
    }

    private static String name(Show s) { return s.foldedTitle() + "/" + s.foldedAuthor(); }

    /** The address a show has now, for episodes kept under its old one. */
    private String current(String key) {
        for (int i = 0; i < 5; i++) { String n = prefs.getString("moved:" + key, null); if (n == null || n.equals(key)) break; key = n; }
        return key;
    }

    /** Called after a successful download. */
    boolean setRemote(byte[] json, List<Show> parsed, String updated) {
        synchronized (Store.class) {
            List<Show> was = remote();
            if (!Net.writeFile(new File(app.getFilesDir(), REMOTE_FILE), json)) return false;   // keep the old list and try again later
            if (!was.isEmpty() || lost().length() > 0) moved(was.isEmpty() ? parsed : was, parsed);
            remoteCache = parsed;
            changed();
            prefs.edit().putLong(KEY_LAST_SYNC, System.currentTimeMillis()).putString(KEY_LIST_UPDATED, updated).apply();
            return true;
        }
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
        changed();
    }

    private Set<String> set(String k) { return new HashSet<>(prefs.getStringSet(k, new HashSet<String>())); }

    private void putSet(String k, Set<String> v) { prefs.edit().putStringSet(k, v).apply(); changed(); }

    private Map<String, Show> byKey() {
        synchronized (Store.class) {
            if (byKeyCache == null) {
                Set<String> hidden = set(KEY_HIDDEN);
                Map<String, Show> m = new HashMap<>();
                for (Show s : remote()) if (!hidden.contains(s.key())) m.put(s.key(), s);
                for (Show s : local()) if (!hidden.contains(s.key())) m.put(s.key(), s);
                for (Show s : m.values()) if (s.imageUrl.isEmpty()) s.imageUrl = prefs.getString("img:" + s.key(), "");
                byKeyCache = m;
            }
            return byKeyCache;
        }
    }

    /** Every allowed show, sorted by title. Treat as read-only. */
    public List<Show> shows() {
        synchronized (Store.class) {
            if (showsCache == null) {
                List<Show> out = new ArrayList<>(byKey().values());
                Collections.sort(out, (a, b) -> a.title.compareToIgnoreCase(b.title));
                showsCache = Collections.unmodifiableList(out);
            }
            return showsCache;
        }
    }

    private Set<String> mine() {
        synchronized (Store.class) {
            if (mineCache == null) mineCache = set(KEY_MINE);
            return mineCache;
        }
    }

    /** Shows the user follows (and that are still allowed). */
    public List<Show> myShows() {
        List<Show> out = new ArrayList<>();
        for (Show s : shows()) if (mine().contains(s.key())) out.add(s);
        return out;
    }

    public boolean isMine(String feedUrl) { String k = key(feedUrl); return mine().contains(k) || mine().contains(current(k)); }

    boolean isMine(Show s) { return mine().contains(s.key()); }

    /** Allowed shows in a Browse topic, best known first. */
    List<Show> inTopic(String topic) {
        List<Show> out = new ArrayList<>();
        for (Show s : shows()) if (s.topics.contains(topic)) out.add(s);
        Collections.sort(out, (a, b) -> a.rank - b.rank);
        return out;
    }

    /** Shows most like this one: shared topics count most, then the same host and language, then how well known. */
    List<Show> like(Show to, int max) {
        final java.util.Map<Show, Integer> score = new HashMap<>();
        boolean he = hebrew(to.title);
        String host = to.foldedAuthor();
        Set<String> no = new Library(app).notFor();
        for (Show s : shows()) {
            if (s == to || s.key().equals(to.key()) || isMine(s) || s.imageUrl.isEmpty() || no.contains(s.key())) continue;
            int n = 0;
            for (String t : s.topics) if (to.topics.contains(t)) n += 10;
            if (host.length() > 3 && s.foldedAuthor().equals(host)) n += 12;
            if (n == 0) continue;
            if (hebrew(s.title) == he) n += 6;
            score.put(s, n * 1000 - Math.min(s.rank, 9999) / 4);
        }
        List<Show> out = new ArrayList<>(score.keySet());
        Collections.sort(out, (a, b) -> score.get(b) - score.get(a));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    private static boolean hebrew(String s) { for (int i = 0; i < s.length(); i++) if (s.charAt(i) >= 0x5d0 && s.charAt(i) <= 0x5ea) return true; return false; }

    /** After a restore: read everything again. */
    static void reload() { changed(); progressVersion++; }

    /** Everything from the same host. */
    List<Show> byHost(String folded) {
        List<Show> out = new ArrayList<>();
        for (Show s : shows()) if (s.foldedAuthor().equals(folded)) out.add(s);
        Collections.sort(out, (a, b) -> a.rank - b.rank);
        return out;
    }

    List<Show> popular(int max) {
        List<Show> out = new ArrayList<>();
        for (Show s : shows()) if (s.rank < 9999) out.add(s);
        Collections.sort(out, (a, b) -> a.rank - b.rank);
        if (out.isEmpty()) {                                  // a list without ranks: any vetted show with artwork, in a fixed mixed order
            for (Show s : shows()) if (s.prevetted && !s.imageUrl.isEmpty()) out.add(s);
            Collections.shuffle(out, new java.util.Random(7));
        }
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    public void setMine(String feedUrl, boolean mine) {
        synchronized (Store.class) {
            Set<String> s = set(KEY_MINE);
            if (mine) s.add(key(feedUrl)); else s.remove(key(feedUrl));
            putSet(KEY_MINE, s);
        }
    }

    public boolean isAllowed(String feedUrl) { return find(feedUrl) != null; }

    public Show find(String feedUrl) { if (feedUrl == null) return null; String k = key(feedUrl); Show s = byKey().get(k); return s != null ? s : byKey().get(current(k)); }

    /** Approves a show on this phone and follows it. Returns false if it was already allowed. */
    public boolean add(Show show) {
        synchronized (Store.class) {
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
    }

    /** Refreshes title/art for a show approved on this phone. Never adds. */
    public void updateMeta(String feedUrl, String title, String author, String image) {
        synchronized (Store.class) {
            List<Show> list = local();
            String k = key(feedUrl);
            Show known = find(feedUrl);
            if (known != null && known.imageUrl.isEmpty() && image != null && !image.isEmpty()) {
                known.imageUrl = image;                          // remember artwork the shared list doesn't have
                prefs.edit().putString("img:" + k, image).apply();
                version++;
            }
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
    }

    /** Blocks a show on this phone, whichever list it came from. */
    public void remove(String feedUrl) {
        synchronized (Store.class) {
            String k = key(feedUrl);
            List<Show> out = new ArrayList<>();
            for (Show s : local()) if (!key(s.feedUrl).equals(k)) out.add(s);
            saveLocal(out);
            Set<String> hidden = set(KEY_HIDDEN);
            hidden.add(k);
            putSet(KEY_HIDDEN, hidden);
            setMine(feedUrl, false);
            // nothing of it stays behind: downloads, queue, saved
            Library lib = new Library(app);
            List<Episode> files = new ArrayList<>();
            for (Episode e : lib.downloads()) if (key(e.feedUrl).equals(k)) files.add(e);
            Downloads.deleteAll(app, files);
            lib.forget(k);
            Widget.update(app);
        }
    }

    // ---- PIN ----
    public boolean hasPin() { return prefs.contains(KEY_PIN); }

    public boolean checkPin(String pin) {
        if (pinWait() > 0) return false;
        boolean ok = hasPin() && hash(pin).equals(prefs.getString(KEY_PIN, ""));
        int wrong = ok ? 0 : prefs.getInt("pin_wrong", 0) + 1;
        prefs.edit().putInt("pin_wrong", wrong).putLong("pin_wrong_up", android.os.SystemClock.elapsedRealtime()).apply();
        return ok;
    }

    /** Seconds until another try is allowed: after 5 wrong PINs, 30 s, then longer each time. */
    int pinWait() {
        int wrong = prefs.getInt("pin_wrong", 0);
        if (wrong < 5) return 0;
        // time since the phone started, which changing the clock doesn't affect; after a restart, count from the restart
        long up = android.os.SystemClock.elapsedRealtime(), at = prefs.getLong("pin_wrong_up", 0);
        long gone = (up >= at ? up - at : up) / 1000;
        return (int) Math.max(0, Math.min(3600, 30L << Math.min(7, wrong - 5)) - gone);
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
    /** Audio that moved: old address to new. Places, played marks and lists go along. */
    void renamed(Map<String, String> to) {
        SharedPreferences.Editor e = progress.edit();
        for (Map.Entry<String, String> m : to.entrySet()) {
            int ms = position(m.getKey());
            if (ms > 0 && position(m.getValue()) == 0) e.putInt("p:" + m.getValue(), ms);
            if (played(m.getKey())) e.putBoolean("done:" + m.getValue(), true);
            e.remove("p:" + m.getKey()).remove("done:" + m.getKey()).remove("at:" + m.getKey());
        }
        e.apply();
        progressVersion++;
        new Library(app).renamed(to);
        Downloads.renamed(app, to);
    }

    /** Is anything kept about this address? */
    boolean knows(String audioUrl) { return position(audioUrl) > 0 || played(audioUrl); }

    /** Goes up when an episode is marked played or unplayed. */
    static int progressVersion;

    public int position(String audioUrl) { return audioUrl.equals(place.getString("u", "")) ? place.getInt("ms", 0) : progress.getInt("p:" + audioUrl, 0); }

    /** While playing: only the small file. */
    void setPlace(String audioUrl, int ms) {
        String was = place.getString("u", "");
        if (!was.isEmpty() && !was.equals(audioUrl)) progress.edit().putInt("p:" + was, place.getInt("ms", 0)).apply();
        place.edit().putString("u", audioUrl).putInt("ms", ms).apply();
    }

    /** Places from another app, in one write. Kept only where they are further on than the place here, in episodes not finished here. */
    void addPlaces(Map<String, Integer> at) {
        SharedPreferences.Editor e = progress.edit();
        for (Map.Entry<String, Integer> m : at.entrySet()) {
            if (played(m.getKey()) || position(m.getKey()) >= m.getValue()) continue;
            clearPlace(m.getKey());
            e.putInt("p:" + m.getKey(), m.getValue());
        }
        e.apply();
        progressVersion++;
    }

    private void clearPlace(String audioUrl) { if (audioUrl.equals(place.getString("u", ""))) place.edit().clear().apply(); }

    public void setPosition(String audioUrl, int ms) { clearPlace(audioUrl); progress.edit().putInt("p:" + audioUrl, ms).putLong("at:" + audioUrl, System.currentTimeMillis()).apply(); }

    /** When they last stopped listening to it, or 0. */
    long leftAt(String audioUrl) { return progress.getLong("at:" + audioUrl, 0); }

    public boolean played(String audioUrl) { return progress.getBoolean("done:" + audioUrl, false); }

    public void setPlayed(String audioUrl, boolean done) {
        SharedPreferences.Editor e = progress.edit().putBoolean("done:" + audioUrl, done);
        if (done) { e.remove("p:" + audioUrl); clearPlace(audioUrl); }
        if (done != played(audioUrl)) progressVersion++;
        e.apply();
    }

    /** One write for a whole show. Returns the ones that changed, so it can be undone. */
    List<Episode> setAllPlayed(List<Episode> all, boolean done) {
        SharedPreferences.Editor e = progress.edit();
        List<Episode> changed = new ArrayList<>();
        for (Episode x : all) if (played(x.audioUrl) != done) {
            e.putBoolean("done:" + x.audioUrl, done);
            changed.add(x);
        }
        progressVersion++;
        e.apply();
        return changed;
    }
}
