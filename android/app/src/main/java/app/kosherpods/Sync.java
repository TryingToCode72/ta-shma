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
        if (shows.isEmpty()) throw new Exception("List could not be read");
        Store store = new Store(c);
        int before = store.shows().size();
        if (!store.setRemote(data, updated)) throw new Exception("Couldn't save the list");
        // a list that suddenly lost half its shows may be a mistake: hide them, but keep the files until the next check
        if (shows.size() * 2 > before) Downloads.dropNotAllowed(c);
        Widget.update(c);
        return shows.size();
    }
}
