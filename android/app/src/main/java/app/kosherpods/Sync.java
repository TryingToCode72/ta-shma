package app.kosherpods;

import android.content.Context;

import org.json.JSONObject;

import java.util.List;

/** Downloads the shared allowed list. */
final class Sync {
    static boolean due(Context c) {
        return System.currentTimeMillis() - new Store(c).lastSync() > Config.SYNC_EVERY_MS;
    }

    /** Blocking. Returns the number of shows in the downloaded list. */
    static int run(Context c) throws Exception {
        byte[] data = Net.get(Config.ALLOWLIST_URL + "?t=" + (System.currentTimeMillis() / 60000));
        List<Show> shows = Store.parseRemote(data);
        String updated = "";
        try {
            updated = new JSONObject(new String(data, "UTF-8")).optString("updated", "");
        } catch (Exception ignored) {
        }
        // refuse an obviously broken download rather than wiping the list
        if (shows.isEmpty() && new String(data, "UTF-8").length() > 200) throw new Exception("List could not be read");
        new Store(c).setRemote(data, updated);
        return shows.size();
    }
}
