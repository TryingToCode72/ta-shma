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
 * Never the PIN, nor shows approved or blocked on this phone: a file must not be a way around those.
 */
final class Backup {
    private static final String[] FILES = {"kosherpods", "kosherpods_progress", "kosherpods_library", "kosherpods_stats"};

    private static boolean keep(String file, String key) {
        if (file.equals("kosherpods")) return key.equals("mine");
        if (file.equals("kosherpods_library")) return !key.startsWith("dl:") && !key.equals("downloads") && !key.equals("latest") && !key.equals("feedCheck") && !key.equals("ahead");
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
            all.put(f, o);
        }
        return new JSONObject().put("tashma", 1).put("data", all).toString().getBytes("UTF-8");
    }

    /** Returns how many followed shows came back. Shows that aren't allowed here are left out. */
    static int restore(Context c, byte[] file) throws Exception {
        JSONObject in = new JSONObject(new String(file, "UTF-8"));
        if (in.optInt("tashma") != 1) throw new Exception("Not a Ta Shma backup");
        JSONObject all = in.getJSONObject("data");
        Store store = new Store(c);
        int shows = 0;
        for (String f : FILES) {
            JSONObject o = all.optJSONObject(f);
            if (o == null) continue;
            SharedPreferences.Editor p = c.getSharedPreferences(f, Context.MODE_PRIVATE).edit();
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                if (!keep(f, k)) continue;
                JSONArray a = o.getJSONArray(k);
                switch (a.getString(0)) {
                    case "b": p.putBoolean(k, a.getBoolean(1)); break;
                    case "i": p.putInt(k, a.getInt(1)); break;
                    case "l": p.putLong(k, a.getLong(1)); break;
                    case "f": p.putFloat(k, (float) a.getDouble(1)); break;
                    case "s": p.putString(k, a.getString(1)); break;
                    case "set": {
                        Set<String> s = new HashSet<>();
                        if (k.equals("mine")) for (Show m : store.myShows()) s.add(m.key());           // adds to what is followed already
                        JSONArray l = a.getJSONArray(1);
                        for (int i = 0; i < l.length(); i++) if (!k.equals("mine") || store.isAllowed("https://" + l.getString(i))) s.add(l.getString(i));
                        if (k.equals("mine")) shows = s.size();
                        p.putStringSet(k, s);
                        break;
                    }
                    default: break;
                }
            }
            p.commit();
        }
        Library.reload();
        Store.reload();
        new Library(c).setLastFeedCheck(0);
        return shows;
    }
}
