package app.kosherpods;

import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Environment;

import java.io.File;

/** Episode downloads through the system download manager, into the app's own folder (no permissions needed). */
final class Downloads {
    static final int NONE = 0, QUEUED = 1, RUNNING = 2, DONE = 3, FAILED = 4;

    static File file(Context c, String audioUrl) {
        File dir = c.getExternalFilesDir(Environment.DIRECTORY_PODCASTS);
        if (dir == null) dir = new File(c.getFilesDir(), "podcasts");
        dir.mkdirs();
        return new File(dir, Net.sha(audioUrl) + ".audio");
    }

    /** The file to play, or null if not fully downloaded. */
    static File local(Context c, String audioUrl) {
        File f = file(c, audioUrl);
        if (!f.exists() || f.length() < 1024) return null;
        int st = state(c, audioUrl);
        return st == DONE || st == NONE ? f : null;   // NONE: record gone but file complete
    }

    /** What the system download manager last said, by download id: {status, percent}. */
    private static java.util.Map<Long, int[]> seen = new java.util.HashMap<>();
    private static long seenAt;
    private static volatile boolean asked;
    /** Finished downloads: their state never needs asking again. */
    private static final java.util.Set<String> FINISHED = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    /** One query covers every download, at most once a second. */
    private static synchronized java.util.Map<Long, int[]> all(Context c) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (seenAt != 0 && now - seenAt < 1000) return seen;
        java.util.Map<Long, int[]> m = new java.util.HashMap<>();
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        boolean ok = false;
        try (Cursor cur = dm == null ? null : dm.query(new DownloadManager.Query())) {
            while (cur != null && cur.moveToNext()) {
                long done = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                long total = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                m.put(cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)),
                        new int[]{cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)), total > 0 ? (int) (done * 100 / total) : -1});
            }
            ok = cur != null;
        } catch (Exception ignored) {
        }
        if (ok) { seen = m; asked = true; }              // otherwise go by the last answer
        seenAt = now;
        return seen;
    }

    private static synchronized void changed() { seenAt = 0; }

    static int state(Context c, String audioUrl) {
        if (FINISHED.contains(audioUrl)) return DONE;
        Library lib = new Library(c);
        if (!lib.isDownload(audioUrl)) return NONE;             // the usual answer, straight from memory
        long id = lib.downloadId(audioUrl);
        int[] d = id < 0 ? null : all(c).get(id);
        int s = d == null ? id >= 0 && !asked ? QUEUED : file(c, audioUrl).exists() ? DONE : NONE
                : d[0] == DownloadManager.STATUS_SUCCESSFUL ? DONE
                : d[0] == DownloadManager.STATUS_FAILED ? FAILED
                : d[0] == DownloadManager.STATUS_RUNNING ? RUNNING : QUEUED;
        if (s == DONE) FINISHED.add(audioUrl);
        return s;
    }

    /** 0-100, or -1 if unknown. */
    static int percent(Context c, String audioUrl) {
        int[] d = all(c).get(new Library(c).downloadId(audioUrl));
        return d == null ? -1 : d[1];
    }

    /** Is anything still waiting or downloading? */
    static boolean busy(Context c) {
        for (Episode e : new Library(c).downloads()) {
            int s = state(c, e.audioUrl);
            if (s == RUNNING || s == QUEUED) return true;
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    static boolean online(Context c) {
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo n = cm == null ? null : cm.getActiveNetworkInfo();
        return n != null && n.isConnected();
    }

    private static final java.util.Map<String, Long> SIZES = new java.util.concurrent.ConcurrentHashMap<>();

    /** Bytes on the phone, remembered once the download is finished. */
    static long size(Context c, String audioUrl) {
        Long s = SIZES.get(audioUrl);
        if (s != null) return s;
        long n = file(c, audioUrl).length();
        if (FINISHED.contains(audioUrl)) SIZES.put(audioUrl, n);
        return n;
    }

    /** Files of shows that are no longer allowed: they can't be played, so they shouldn't fill the phone. */
    static void dropNotAllowed(Context c) {
        Store store = new Store(c);
        for (Episode e : new Library(c).downloads()) if (!store.isAllowed(e.feedUrl)) delete(c, e.audioUrl);
    }

    static boolean onWifi(Context c) {
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        return !cm.isActiveNetworkMetered();
    }

    /** Starts a download. Returns false with a reason toast if it can't. */
    static boolean start(Context c, Episode e) { return start(c, e, false); }

    /** anyNetwork: this once, also on mobile data. */
    static boolean start(Context c, Episode e, boolean anyNetwork) {
        if (!new Store(c).isAllowed(e.feedUrl)) return false;
        Library lib = new Library(c);
        int st = state(c, e.audioUrl);
        if (st == DONE || st == RUNNING || st == QUEUED) { lib.addDownload(e); return true; }
        File f = file(c, e.audioUrl);
        if (f.exists()) f.delete();
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) return false;
        try {
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(e.audioUrl))
                    .setTitle(e.title)
                    .setDescription(e.showTitle)
                    .setDestinationUri(Uri.fromFile(f))
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setAllowedOverMetered(anyNetwork || !lib.wifiOnly())
                    .setAllowedOverRoaming(false);
            r.addRequestHeader("User-Agent", "TaShma/1.0 (Android podcast player)");
            long id = dm.enqueue(r);
            lib.setDownloadId(e.audioUrl, id);
            lib.addDownload(e);
            changed();
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    /** Waiting for Wi-Fi while the phone is on mobile data. */
    static boolean waitsForWifi(Context c, String audioUrl) { return state(c, audioUrl) == QUEUED && online(c) && !onWifi(c); }

    static void now(Context c, Episode e) { delete(c, e.audioUrl); start(c, e, true); }

    /** The Wi-Fi setting changed: the system keeps the old rule for downloads already in line, so line them up again. */
    static void requeue(Context c) {
        for (Episode e : new Library(c).downloads()) if (state(c, e.audioUrl) == QUEUED) { delete(c, e.audioUrl); start(c, e); }
    }

    static void delete(Context c, String audioUrl) {
        Library lib = new Library(c);
        long id = lib.downloadId(audioUrl);
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        if (id >= 0 && dm != null) {
            try { dm.remove(id); } catch (Exception ignored) { }
        }
        File f = file(c, audioUrl);
        if (f.exists()) f.delete();
        FINISHED.remove(audioUrl);
        SIZES.remove(audioUrl);
        changed();
        lib.setDownloadId(audioUrl, -1);
        lib.removeDownload(audioUrl);
    }

    static String label(Context c, String audioUrl) {
        switch (state(c, audioUrl)) {
            case DONE: return "Downloaded";
            case RUNNING: int p = percent(c, audioUrl); return "Downloading" + (p >= 0 ? " " + p + "%" : "…");
            case QUEUED: return !online(c) ? "Waiting for a connection" : !onWifi(c) && new Library(c).wifiOnly() ? "Waiting for Wi-Fi" : "Waiting";
            case FAILED: return "Download failed";
            default: return "";
        }
    }
}
