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

    static int state(Context c, String audioUrl) {
        long id = new Library(c).downloadId(audioUrl);
        if (id < 0) return file(c, audioUrl).exists() ? DONE : NONE;
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) return NONE;
        Cursor cur = null;
        try {
            cur = dm.query(new DownloadManager.Query().setFilterById(id));
            if (cur == null || !cur.moveToFirst()) return file(c, audioUrl).exists() ? DONE : NONE;
            int s = cur.getInt(cur.getColumnIndex(DownloadManager.COLUMN_STATUS));
            if (s == DownloadManager.STATUS_SUCCESSFUL) return DONE;
            if (s == DownloadManager.STATUS_FAILED) return FAILED;
            if (s == DownloadManager.STATUS_RUNNING) return RUNNING;
            return QUEUED;
        } catch (Exception e) {
            return NONE;
        } finally {
            if (cur != null) cur.close();
        }
    }

    /** 0-100, or -1 if unknown. */
    static int percent(Context c, String audioUrl) {
        long id = new Library(c).downloadId(audioUrl);
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        if (id < 0 || dm == null) return -1;
        Cursor cur = null;
        try {
            cur = dm.query(new DownloadManager.Query().setFilterById(id));
            if (cur == null || !cur.moveToFirst()) return -1;
            long done = cur.getLong(cur.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            long total = cur.getLong(cur.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            return total > 0 ? (int) (done * 100 / total) : -1;
        } catch (Exception e) {
            return -1;
        } finally {
            if (cur != null) cur.close();
        }
    }

    static boolean onWifi(Context c) {
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        return !cm.isActiveNetworkMetered();
    }

    /** Starts a download. Returns false with a reason toast if it can't. */
    static boolean start(Context c, Episode e) {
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
                    .setAllowedOverMetered(!lib.wifiOnly())
                    .setAllowedOverRoaming(false);
            r.addRequestHeader("User-Agent", "TaShma/1.0 (Android podcast player)");
            long id = dm.enqueue(r);
            lib.setDownloadId(e.audioUrl, id);
            lib.addDownload(e);
            return true;
        } catch (Exception ex) {
            return false;
        }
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
        lib.setDownloadId(audioUrl, -1);
        lib.removeDownload(audioUrl);
    }

    static String label(Context c, String audioUrl) {
        switch (state(c, audioUrl)) {
            case DONE: return "⬇ Downloaded";
            case RUNNING: int p = percent(c, audioUrl); return "⬇ Downloading" + (p >= 0 ? " " + p + "%" : "…");
            case QUEUED: return "⬇ Waiting" + (new Library(c).wifiOnly() ? " for Wi-Fi" : "");
            case FAILED: return "Download failed";
            default: return "";
        }
    }
}
