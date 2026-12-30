package app.kosherpods;

import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Environment;

import java.io.File;
import java.util.List;

/** Episode downloads through the system download manager, into the app's own folder (no permissions needed). */
final class Downloads {
    static final int NONE = 0, QUEUED = 1, RUNNING = 2, DONE = 3, FAILED = 4;

    /** Where a finished episode lives: the system tidies away files it still has a record of, so they are renamed and the record dropped. */
    private static File kept(Context c, String audioUrl) { File f = file(c, audioUrl); return new File(f.getParentFile(), f.getName().replace(".audio", ".episode")); }

    private static File have(Context c, String audioUrl) { File k = kept(c, audioUrl); return k.exists() ? k : file(c, audioUrl); }

    private static synchronized void keep(Context c, String audioUrl, long id) {
        File f = file(c, audioUrl);
        if (!f.exists() || !f.renameTo(kept(c, audioUrl))) return;
        new Library(c).setDownloadId(audioUrl, -1);
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        if (id >= 0 && dm != null) try { dm.remove(id); } catch (Exception ignored) { }
    }

    private static File file(Context c, String audioUrl) {
        File dir = c.getExternalFilesDir(Environment.DIRECTORY_PODCASTS);
        if (dir == null) dir = new File(c.getFilesDir(), "podcasts");
        dir.mkdirs();
        return new File(dir, Net.sha(audioUrl) + ".audio");
    }

    /** The file to play, or null if not fully downloaded. */
    static File local(Context c, String audioUrl) {
        int st = state(c, audioUrl);
        if (st != DONE && st != NONE) return null;    // NONE: record gone but file complete
        File f = have(c, audioUrl);
        return f.exists() && f.length() >= 1024 ? f : null;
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

    /** Written down, but not yet handed to the system: they are waiting, not lost. */
    private static final java.util.Set<String> STARTING = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    private static final long ASKED = -2;            // in place of the system's number, until there is one

    /** Takes up what an app that was stopped halfway had still to ask for. */
    static void carryOn(Context c) {
        Library lib = new Library(c);
        for (Episode e : lib.downloads()) if (lib.downloadId(e.audioUrl) == ASKED && !STARTING.contains(e.audioUrl)) { lib.setDownloadId(e.audioUrl, -1); start(c, e); }
    }

    static int state(Context c, String audioUrl) {
        int s = known(c, audioUrl);
        return s == NONE && new Library(c).downloadId(audioUrl) == ASKED ? QUEUED : s;
    }

    private static int known(Context c, String audioUrl) {
        if (FINISHED.contains(audioUrl)) return DONE;
        Library lib = new Library(c);
        if (!lib.isDownload(audioUrl)) return NONE;             // the usual answer, straight from memory
        if (kept(c, audioUrl).exists()) { FINISHED.add(audioUrl); return DONE; }
        long id = lib.downloadId(audioUrl);
        int[] d = id < 0 ? null : all(c).get(id);
        int s = d == null ? id >= 0 && !asked ? QUEUED : file(c, audioUrl).exists() ? DONE : NONE
                : d[0] == DownloadManager.STATUS_SUCCESSFUL ? DONE
                : d[0] == DownloadManager.STATUS_FAILED ? FAILED
                : d[0] == DownloadManager.STATUS_RUNNING ? RUNNING : QUEUED;
        if (s == DONE) { keep(c, audioUrl, id); FINISHED.add(audioUrl); }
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
        long n = have(c, audioUrl).length();
        if (FINISHED.contains(audioUrl)) SIZES.put(audioUrl, n);
        return n;
    }

    /** Files of shows that are no longer allowed: they can't be played, so they shouldn't fill the phone. */
    static void dropNotAllowed(Context c) {
        Store store = new Store(c);
        for (Episode e : new Library(c).downloads()) if (!store.isAllowed(e.feedUrl)) delete(c, e.audioUrl);
    }

    /** May audio be played over the network now? Not on mobile data when that is switched off. */
    static boolean canStream(Context c) { return online(c) && (new Library(c).streamMobile() || onWifi(c)); }

    static boolean onWifi(Context c) {
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        return !cm.isActiveNetworkMetered();
    }

    /** Starts a download. Returns false with a reason toast if it can't. */
    static boolean start(Context c, Episode e) { return start(c, e, false); }

    /** anyNetwork: this once, also on mobile data. */
    static boolean start(Context c, Episode e, boolean anyNetwork) {
        if (e.restored && android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {        // its feed may have to be read first
            final Context app = c.getApplicationContext();
            Net.async(() -> start(app, e, anyNetwork), (ok, x) -> { if (ok == null || !ok) Ui.toast(app, "That episode isn't in the show's feed"); });
            return new Store(c).isAllowed(e.feedUrl);
        }
        if (!begin(c, e, anyNetwork)) return false;
        new Library(c).addDownload(e);
        return true;
    }

    /** Many at once, in the background and with a single write of the list. then runs on the main thread with the number started. */
    static void startAll(Context c, List<Episode> l, final Net.Callback<Integer> then) {
        final Context app = c.getApplicationContext();
        final List<Episode> all = new java.util.ArrayList<>(l);
        Net.async(() -> {
            int n = 0;
            Library lib = new Library(app);
            List<Episode> ask = new java.util.ArrayList<>();
            for (Episode e : all) if (known(app, e.audioUrl) == NONE) ask.add(e);
            for (Episode e : ask) STARTING.add(e.audioUrl);
            lib.askFor(ask, ASKED);                                     // written down first, so none is lost if the app is stopped halfway
            for (int i = 0; i < all.size(); i += 20) {
                List<Episode> part = all.subList(i, Math.min(all.size(), i + 20));
                java.util.Set<String> not = new java.util.HashSet<>();
                for (Episode e : part) try { if (!lib.isDownload(e.audioUrl)) continue;             // called off meanwhile
                    if (begin(app, e, false)) n++; else not.add(e.audioUrl); } finally { STARTING.remove(e.audioUrl); }
                if (!not.isEmpty()) { lib.removeDownloads(not); for (String u : not) lib.setDownloadId(u, -1); }
            }
            return n;
        }, then);
    }

    /** With that setting on, what is in Up Next is downloaded too. */
    static void queue(Context c) {
        final Context app = c.getApplicationContext();
        if (new Library(app).downloadQueue()) Net.async(() -> {
            List<Episode> l = new java.util.ArrayList<>();
            Store store = new Store(app);
            for (Episode e : new Library(app).queue()) if (l.size() < 20 && store.isAllowed(e.feedUrl) && state(app, e.audioUrl) == NONE) l.add(e);
            return l;
        }, (l, x) -> { if (l != null && !l.isEmpty()) startAll(app, l, (n, y) -> { }); });
    }

    static void deleteAll(Context c, List<Episode> l) {
        final Context app = c.getApplicationContext();
        final java.util.Set<String> urls = new java.util.HashSet<>();
        for (Episode e : l) urls.add(e.audioUrl);
        new Library(app).removeDownloads(urls);
        Net.async(() -> { for (String u : urls) drop(app, u); return 0; }, (n, e) -> { });
    }

    private static boolean begin(Context c, Episode e, boolean anyNetwork) {
        Show show = new Store(c).find(e.feedUrl);
        if (show == null) return false;
        if (e.restored && !EpisodeIndex.contains(c, show, e.audioUrl)) try { FeedParser.load(c, show.feedUrl); } catch (Exception ignored) { }
        if (e.restored && !EpisodeIndex.contains(c, show, e.audioUrl)) return false;       // from a backup file: only what is really in the feed
        boolean had = state(c, e.audioUrl) == DONE, ok;
        synchronized (Downloads.class) { ok = enqueue(c, e, anyNetwork); }
        if (ok && !had && !e.chaptersUrl.isEmpty()) CHAPTERS.execute(() -> { try { PlayerService.fileChapters(c.getApplicationContext(), e.chaptersUrl); } catch (Throwable ignored) { } });        // kept for listening offline
        return ok;
    }

    /** One at a time and out of everyone's way; its thread goes when it has nothing to do. */
    private static final java.util.concurrent.ThreadPoolExecutor CHAPTERS = new java.util.concurrent.ThreadPoolExecutor(1, 1, 20, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.LinkedBlockingQueue<>());
    static { CHAPTERS.allowCoreThreadTimeOut(true); }

    private static boolean enqueue(Context c, Episode e, boolean anyNetwork) {
        Library lib = new Library(c);
        int st = known(c, e.audioUrl);
        if (st == DONE || st == RUNNING || st == QUEUED) return true;
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) return false;
        long old = lib.downloadId(e.audioUrl);                 // a failed try still points at the same file
        if (old >= 0) try { dm.remove(old); } catch (Exception ignored) { }
        File f = file(c, e.audioUrl);
        if (f.exists()) f.delete();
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
        final Context app = c.getApplicationContext();
        Net.async(() -> {
            for (Episode e : new Library(app).downloads()) if (state(app, e.audioUrl) == QUEUED
                    || state(app, e.audioUrl) == RUNNING && new Library(app).wifiOnly() && !onWifi(app)) { drop(app, e.audioUrl); begin(app, e, false); }
            return 0;
        }, (n, x) -> { });
    }

    /** Episodes whose address changed: their finished files go along. One that is playing keeps its file until it is done. */
    static void renamed(Context c, java.util.Map<String, String> to) {
        Library lib = new Library(c);
        for (java.util.Map.Entry<String, String> m : lib.moving().entrySet()) if (to.containsKey(m.getValue())) lib.setMoving(m.getKey(), m.getKey().equals(to.get(m.getValue())) ? null : to.get(m.getValue()));      // moved again before the first move was done
        move(c, to);
    }

    private static void move(Context c, java.util.Map<String, String> to) {
        Library lib = new Library(c);
        PlayerService s = PlayerService.get();
        Episode on = s == null ? null : s.episode();
        String busy = on == null ? "" : on.audioUrl;
        for (java.util.Map.Entry<String, String> m : to.entrySet()) {
            String was = m.getKey(), is = m.getValue();
            if (was.equals(is)) continue;
            if (lib.moving().containsKey(is)) lib.setMoving(is, null);          // back where it was
            lib.setMoving(was, null);
            Episode e = null;
            for (Episode x : lib.downloads()) if (x.audioUrl.equals(was)) e = Episode.fromJson(x.toJson());
            if (e == null) continue;
            int st = state(c, was);
            if (was.equals(busy) || is.equals(busy) || st == RUNNING) { lib.setMoving(was, is); continue; }        // later, then
            if (lib.isDownload(is)) { delete(c, was); continue; }
            if (st == DONE) {
                if (!kept(c, was).renameTo(kept(c, is))) continue;
                FINISHED.remove(was);
                SIZES.remove(was);
                lib.renameDownload(was, is);
            } else {                                            // nothing will come from the old address any more
                drop(c, was);
                lib.renameDownload(was, is);
                e.audioUrl = is;
                begin(c, e, false);
            }
        }
    }

    /** Its file may go now, if that is what the listener wants. Also when it is still kept under an address it had before. */
    static void played(Context c, String audioUrl) {
        Library lib = new Library(c);
        if (!lib.deleteWhenPlayed() || lib.isSaved(audioUrl)) return;
        if (state(c, audioUrl) == DONE) delete(c, audioUrl);
        for (java.util.Map.Entry<String, String> m : lib.moving().entrySet()) if (m.getValue().equals(audioUrl) && state(c, m.getKey()) == DONE) { delete(c, m.getKey()); lib.setMoving(m.getKey(), null); }
    }

    /** Many marked as played at once: out of Up Next, and their files deleted if that is wanted. Gives what takes it back. */
    static Runnable played(Context c, List<Episode> l) {
        final Context app = c.getApplicationContext();
        final Library lib = new Library(app);
        java.util.Set<String> urls = new java.util.HashSet<>();
        for (Episode e : l) if (!Rows.isCurrent(e)) urls.add(e.audioUrl);
        final List<Episode> before = lib.queue(), after = new java.util.ArrayList<>(), gone = new java.util.ArrayList<>();
        for (Episode e : before) if (!urls.contains(e.audioUrl)) after.add(e);
        if (after.size() < before.size()) lib.setQueue(after);
        if (lib.deleteWhenPlayed()) for (Episode e : lib.downloads()) if (urls.contains(e.audioUrl) && !lib.isSaved(e.audioUrl) && state(app, e.audioUrl) == DONE) gone.add(e);
        final Runnable files = gone.isEmpty() ? () -> { } : aside(app, gone), queue = after.size() < before.size() ? lib.undoer(before) : () -> { };
        return () -> { queue.run(); files.run(); };
    }

    private static File aside(Context c, String audioUrl) { File k = kept(c, audioUrl); return new File(k.getParentFile(), k.getName().replace(".episode", ".aside")); }

    private static final long ASIDE_MS = 150_000;        // longer than any Undo stays, also with TalkBack

    /** Deletes finished downloads in a way that can be taken back at once, also without a connection: the files only go for good a little later. */
    static Runnable aside(Context c, List<Episode> l) {
        final Context app = c.getApplicationContext();
        final Library lib = new Library(app);
        final List<Episode> all = new java.util.ArrayList<>(l);
        final java.util.Set<String> urls = new java.util.HashSet<>();
        for (Episode e : all) {
            urls.add(e.audioUrl);
            File f = have(app, e.audioUrl), to = aside(app, e.audioUrl);
            to.delete();
            if (f.renameTo(to)) to.setLastModified(System.currentTimeMillis());
        }
        for (String u : urls) drop(app, u);
        lib.removeDownloads(urls);
        Net.MAIN.postDelayed(() -> Net.async(() -> { for (String u : urls) { File f = aside(app, u); if (System.currentTimeMillis() - f.lastModified() >= ASIDE_MS - 5000) f.delete(); } return 0; }, (n, x) -> { }), ASIDE_MS);
        return () -> {
            List<Episode> back = new java.util.ArrayList<>(), again = new java.util.ArrayList<>();
            for (Episode e : all) {
                File f = aside(app, e.audioUrl);
                if (state(app, e.audioUrl) == NONE) (f.exists() && f.renameTo(kept(app, e.audioUrl)) ? back : again).add(e);
            }
            lib.addDownloads(back);
            changed();
            if (!again.isEmpty()) startAll(app, again, (n, x) -> { });
        };
    }

    /** Finishes the moves that had to wait. */
    static void settle(Context c) {
        java.util.Map<String, String> m = new Library(c).moving();
        if (!m.isEmpty()) move(c, m);
    }

    static void settleSoon(Context c) {
        final Context app = c.getApplicationContext();
        Net.MAIN.postDelayed(() -> Net.async(() -> { settle(app); return 0; }, (n, x) -> { }), 3000);
    }

    /** Files that no entry owns any more, left by an app that was stopped halfway. */
    static void tidy(Context c) {
        List<Episode> l = new Library(c).downloads();
        File[] all = file(c, "x").getParentFile().listFiles();
        if (all != null) for (File f : all) if (f.getName().endsWith(".aside") && Math.abs(System.currentTimeMillis() - f.lastModified()) > 2 * ASIDE_MS) f.delete();
        if (l.isEmpty() || all == null) return;
        java.util.Set<String> ours = new java.util.HashSet<>();
        for (Episode e : l) ours.add(Net.sha(e.audioUrl));
        long hour = System.currentTimeMillis() - 3_600_000L;
        for (File f : all) {
            String n = f.getName();
            if ((n.endsWith(".audio") || n.endsWith(".episode")) && f.lastModified() < hour && !ours.contains(n.substring(0, n.indexOf('.')))) f.delete();
        }
    }

    static void delete(Context c, String audioUrl) {
        drop(c, audioUrl);
        new Library(c).removeDownload(audioUrl);
    }

    private static void drop(Context c, String audioUrl) {
        Library lib = new Library(c);
        long id = lib.downloadId(audioUrl);
        DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        if (id >= 0 && dm != null) {
            try { dm.remove(id); } catch (Exception ignored) { }
        }
        for (File f : new File[]{file(c, audioUrl), kept(c, audioUrl)}) if (f.exists()) f.delete();
        FINISHED.remove(audioUrl);
        SIZES.remove(audioUrl);
        lib.setTries(audioUrl, 0);
        changed();
        lib.setDownloadId(audioUrl, -1);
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
