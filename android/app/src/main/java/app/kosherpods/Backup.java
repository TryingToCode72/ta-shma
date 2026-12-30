package app.kosherpods;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Everything a listener would miss on a new phone, as one file: follows, places in episodes, lists and settings.
 * Never the PIN, nor shows approved or blocked on this phone: a file must not be a way around those,
 * and episodes from one are checked against their show's feed when they play.
 */
final class Backup {
    private static final String[] FILES = {"kosherpods", "kosherpods_progress", "kosherpods_library", "kosherpods_stats"};

    private static boolean keep(String file, String key) {
        if (file.equals("kosherpods")) return key.equals("mine");
        if (file.equals("kosherpods_library")) return !key.startsWith("dl:") && !key.equals("downloads") && !key.equals("latest") && !key.equals("feedCheck") && !key.equals("ahead") && !key.equals("nextup") && !key.equals("importLeft");
        return true;
    }

    static byte[] save(Context c) throws Exception {
        JSONObject all = new JSONObject();
        for (String f : FILES) {
            JSONObject o = new JSONObject();
            for (Map.Entry<String, ?> e : c.getSharedPreferences(f, Context.MODE_PRIVATE).getAll().entrySet()) {
                if (!keep(f, e.getKey())) continue;
                Object v = e.getValue();
                JSONArray a = new JSONArray();                  // the kind of value, then the value
                if (v instanceof Boolean) a.put("b").put(v);
                else if (v instanceof Integer) a.put("i").put(v);
                else if (v instanceof Long) a.put("l").put(v);
                else if (v instanceof Float) a.put("f").put(((Float) v).doubleValue());
                else if (v instanceof String) a.put("s").put(v);
                else if (v instanceof Set) a.put("set").put(new JSONArray((Set<?>) v));
                else continue;
                o.put(e.getKey(), a);
            }
            if (f.equals("kosherpods_progress")) {            // the place in the episode playing now is kept apart
                SharedPreferences now = c.getSharedPreferences("kosherpods_place", Context.MODE_PRIVATE);
                if (now.contains("u")) o.put("p:" + now.getString("u", ""), new JSONArray().put("i").put(now.getInt("ms", 0)));
            }
            all.put(f, o);
        }
        return new JSONObject().put("tashma", 1).put("names", new Store(c).names()).put("data", all).toString().getBytes("UTF-8");
    }

    /** What kind of value a key holds, or null if the app has no such key. Nothing else is taken from a file. */
    private static String kind(String file, String k) {
        if (file.equals("kosherpods")) return "set";
        if (file.equals("kosherpods_progress")) return k.startsWith("p:") ? "i" : k.startsWith("done:") ? "b" : null;
        if (file.equals("kosherpods_stats")) return "i";
        if (list(k) || k.equals("playlists") || k.equals("searches")) return "s";
        if (k.equals("dropped") || k.equals("notFor") || k.equals("pinned")) return "set";
        if (k.startsWith("show:")) {
            String w = k.substring(k.lastIndexOf(':') + 1);
            return w.equals("speed") ? "f" : w.equals("seen") ? "l" : w.equals("intro") || w.equals("outro") || w.equals("keep") || w.equals("autoq") ? "i"
                    : w.equals("autodl") || w.equals("alerts") || w.equals("oldest") || w.equals("serial") || w.equals("boost") || w.equals("trim") ? "b" : null;
        }
        if (k.startsWith("listen:") || java.util.Arrays.asList("skipBack", "skipFwd", "libSort", "savedSort", "checkHours").contains(k)) return "i";
        if (k.equals("speed")) return "f";
        return java.util.Arrays.asList("trimSilence", "stepBack", "boost", "autoNext", "keepPlaying", "welcomed", "wifiOnly", "hidePlayed", "autoDelete", "alerts", "libGrid", "dlSaved", "nextSkips", "streamMobile", "dlQueue", "autodlAll").contains(k) ? "b" : null;
    }

    /** Numbers the app could have written itself. */
    private static int within(String k, int n) {
        if (k.equals("skipBack") || k.equals("skipFwd")) return Math.max(5, Math.min(300, n));
        if (k.equals("checkHours")) return Math.max(1, Math.min(24, n));
        if (k.equals("libSort") || k.equals("savedSort") || k.endsWith(":autoq")) return n < 0 || n > 2 ? 0 : n;
        return Math.max(0, Math.min(k.endsWith(":keep") ? 50 : 3600, n));
    }

    private static boolean list(String k) { return k.equals("queue") || k.equals("saved") || k.equals("history") || k.startsWith("pl:"); }

    /**
     * Adds what the file holds to this phone: lists are joined, the later place in an episode wins, and settings are taken over.
     * The whole file is read and checked before anything is written. Returns how many followed shows are allowed here.
     */
    static int restore(Context c, byte[] file) throws Exception {
        JSONObject in = new JSONObject(new String(file, "UTF-8"));
        if (in.optInt("tashma") != 1) throw new Exception("Not a Ta Shma backup");
        JSONObject all = in.getJSONObject("data");
        java.util.List<SharedPreferences.Editor> ready = new java.util.ArrayList<>();
        for (String f : FILES) {
            JSONObject o = all.optJSONObject(f);
            if (o == null) continue;
            SharedPreferences now = c.getSharedPreferences(f, Context.MODE_PRIVATE);
            SharedPreferences.Editor p = now.edit();
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next(), kind = keep(f, k) ? kind(f, k) : null;
                JSONArray a = o.getJSONArray(k);
                if (kind == null || !kind.equals(a.getString(0))) continue;
                boolean most = f.equals("kosherpods_progress") || f.equals("kosherpods_stats");
                switch (kind) {
                    case "b": p.putBoolean(k, a.getBoolean(1) || most && now.getBoolean(k, false)); break;
                    case "i": p.putInt(k, most ? Math.max(a.getInt(1), now.getInt(k, 0)) : within(k, a.getInt(1))); break;
                    case "l": p.putLong(k, Math.max(a.getLong(1), now.getLong(k, 0))); break;
                    case "f": p.putFloat(k, a.getDouble(1) <= 0 ? k.equals("speed") ? 1f : 0f : Math.max(0.5f, Math.min(3f, (float) a.getDouble(1)))); break;
                    case "s": p.putString(k, k.equals("searches") ? new JSONArray(a.getString(1)).toString() : join(now.getString(k, "[]"), a.getString(1), list(k) ? "a" : "id")); break;
                    default: {
                        Set<String> s = new HashSet<>(now.getStringSet(k, new HashSet<String>()));
                        JSONArray l = a.getJSONArray(1);
                        for (int i = 0; i < l.length(); i++) s.add(l.getString(i));
                        p.putStringSet(k, s);                       // follows of shows not allowed here stay hidden until they are
                    }
                }
            }
            ready.add(p);
        }
        for (SharedPreferences.Editor p : ready) p.commit();
        Library.reload();
        Store.reload();
        if (in.optJSONObject("names") != null) new Store(c).adopt(in.getJSONObject("names"));
        new Library(c).setLastFeedCheck(0);
        Widget.update(c);
        return new Store(c).myShows().size();
    }

    /** This phone's items, then those of the file that aren't there yet. */
    private static String join(String here, String there, String id) throws Exception {
        JSONArray out = new JSONArray(here), more = new JSONArray(there);
        Set<String> have = new HashSet<>();
        for (int i = 0; i < out.length(); i++) have.add(out.getJSONObject(i).optString(id));
        for (int i = 0; i < more.length(); i++) {
            JSONObject x = more.getJSONObject(i);
            if (id.equals("a")) x.put("r", true);
            if (have.add(x.getString(id))) out.put(x);
        }
        return out.toString();
    }
}
