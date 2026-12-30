package app.kosherpods;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Checks followed shows for new episodes, for Home, notifications and auto-download. */
public class Feeds extends JobService {
    private static final long EVERY_MS = 60L * 60 * 1000;
    private static final int PER_SHOW = 40, MAX = 300, DAYS = 30;
    private static final String CHANNEL = "new_episodes";
    static volatile boolean running;

    static boolean due(Context c) { long gone = System.currentTimeMillis() - new Library(c).lastFeedCheck(); return gone < 0 || gone > EVERY_MS; }

    /** Refreshes in the background; then runs on the main thread when finished. */
    static void refresh(Context c, final Runnable then) {
        final Context app = c.getApplicationContext();
        synchronized (WAITING) {
            WAITING.add(then);
            if (running) { again = true; return; }        // something was followed meanwhile: go round once more
            running = true;
        }
        new Thread(() -> {
            boolean more = true;
            while (more) {
                again = false;
                try {
                    List<Episode> fresh = check(app);
                    Library lib = new Library(app);
                    if (!fresh.isEmpty()) lib.join("untold", fresh.size() > 30 ? fresh.subList(0, 30) : fresh);           // Home strikes off what it shows; the next check tells the rest
                } catch (Throwable ignored) { }
                synchronized (WAITING) {
                    for (Runnable r : WAITING) Net.MAIN.post(r);
                    more = again;
                    if (more) continue;
                    WAITING.clear();
                    running = false;
                }
            }
        }, "feeds").start();
    }

    private static final List<Runnable> WAITING = new ArrayList<>();
    private static volatile boolean again;

    /** Blocking. Returns episodes that weren't known before. */
    static List<Episode> check(Context c) throws Exception { synchronized (ONE) { return look(c); } }        // two at once would each announce the same episode

    private static final Object ONE = new Object();

    private static List<Episode> look(final Context c) throws Exception {
        final Store store = new Store(c);
        final Library lib = new Library(c);
        Downloads.settle(c);
        for (Episode e : lib.downloads()) {
            int n = Downloads.state(c, e.audioUrl) == Downloads.FAILED ? lib.tries(e.audioUrl) : 9;          // asking also takes finished files over from the system
            if (n < 3 && Downloads.start(c, e)) lib.setTries(e.audioUrl, n + 1);
        }
        Downloads.carryOn(c);
        Downloads.tidy(c);
        List<Episode> old = lib.latest();
        // first run after an update: what the list already shows isn't new
        for (Episode e : old) if (lib.newestSeen(e.feedUrl) == 0) lib.setNewestSeen(e.feedUrl, e.pubMillis);
        final List<Episode> fresh = Collections.synchronizedList(new ArrayList<Episode>());
        final List<Episode> found = Collections.synchronizedList(new ArrayList<Episode>());
        final java.util.Map<String, Long> dates = new java.util.concurrent.ConcurrentHashMap<>();       // written down last: stopped halfway, the next check finds the same episodes again
        final Set<String> ok = Collections.synchronizedSet(new HashSet<String>());
        final java.util.concurrent.atomic.AtomicBoolean late = new java.util.concurrent.atomic.AtomicBoolean();
        ExecutorService pool = Executors.newFixedThreadPool(3);
        for (final Show s : store.myShows()) pool.execute(() -> {
            try {
                FeedParser.Feed f = FeedParser.load(c, s.feedUrl);
                if (late.get()) return;
                if (s.imageUrl.isEmpty()) store.updateMeta(s.feedUrl, "", "", f.imageUrl);
                long month = System.currentTimeMillis() - DAYS * 86_400_000L;
                for (int i = 0; !f.fromCache && i < Math.min(PER_SHOW, f.episodes.size()); i++) {       // always the newest one, and a month's worth
                    if (i > 0 && f.episodes.get(i).pubMillis < month) break;
                    found.add(f.episodes.get(i).withShow(s).brief());
                }
                if (!f.fromCache) ok.add(s.key());
                else return;
                long seen = lib.newestSeen(s.feedUrl), newest = seen;
                for (Episode e : f.episodes) {
                    if (e.pubMillis <= seen) break;                       // newest first
                    if (e.pubMillis > System.currentTimeMillis()) { if (!lib.announce(e.audioUrl)) continue; }     // dated ahead by mistake: told once
                    else newest = Math.max(newest, e.pubMillis);
                    if (seen > 0 && !store.played(e.audioUrl) && (e.pubMillis > System.currentTimeMillis() || !lib.announced(e.audioUrl)) && fresh.size() < 400) fresh.add(e.withShow(s));
                }
                if (seen == 0 && newest == 0) newest = 1;
                if (newest > seen) dates.put(s.feedUrl, newest);
            } catch (Throwable ignored) {
            }
        });
        pool.shutdown();
        if (!pool.awaitTermination(4, TimeUnit.MINUTES)) { late.set(true); pool.shutdownNow(); }       // the rest get their turn next time
        // keep what we knew about shows that couldn't be reached
        for (Episode e : old) if (!ok.contains(Store.key(e.feedUrl)) && store.isMine(e.feedUrl)) found.add(e);
        List<Episode> all = new ArrayList<>(found);
        Collections.sort(all, (a, b) -> Long.compare(b.pubMillis, a.pubMillis));
        Set<String> once = new HashSet<>();
        for (int i = 0; i < all.size(); ) if (!once.add(Store.key(all.get(i).feedUrl)) && i >= MAX) all.remove(i); else i++;     // each show keeps its newest
        lib.setLatest(all);
        BrowseService.changed();
        if (!ok.isEmpty()) lib.setLastFeedCheck(System.currentTimeMillis());
        List<Episode> out = new ArrayList<>(fresh);
        Collections.sort(out, (a, b) -> Long.compare(b.pubMillis, a.pubMillis));
        for (int i = 0; i < out.size(); i++) {                          // oldest first, so they keep their order in Up Next
            Episode e = out.get(out.size() - 1 - i);
            int where = lib.autoQueue(e.feedUrl);
            if (where > 0 && !lib.inQueue(e.audioUrl)) e.auto = true;
            if (where > 0 && !lib.inQueue(e.audioUrl)) lib.enqueue(e.brief(), where == 1);
        }
        Set<String> trimmed = new HashSet<>();
        for (Episode e : out) if (lib.autoDownload(e.feedUrl) && Downloads.state(c, e.audioUrl) == Downloads.NONE) {
            e.auto = true;
            if (Downloads.start(c, e)) trimmed.add(e.feedUrl);
        }
        for (String f : trimmed) trim(c, f, false);
        Downloads.queue(c);
        for (java.util.Map.Entry<String, Long> d : dates.entrySet()) lib.setNewestSeen(d.getKey(), d.getValue());
        return out;
    }

    /** Keeps only the newest downloads of a show, if a limit is set. Saved episodes always stay. */
    static void trim(Context c, String feed, boolean all) {
        for (Episode e : extra(c, feed, all)) Downloads.delete(c, e.audioUrl);
    }

    /** What that would delete. all: also the ones they chose to download themselves. */
    static List<Episode> extra(Context c, String feed, boolean all) {
        Library lib = new Library(c);
        Store store = new Store(c);
        int keep = lib.keepNewest(feed);
        List<Episode> mine = new ArrayList<>(), out = new ArrayList<>();
        if (keep <= 0) return out;
        Set<String> wanted = new HashSet<>();               // lined up by hand, or by a setting that asks for the files
        for (Episode e : lib.queue()) if (!e.auto || lib.downloadQueue()) wanted.add(e.audioUrl);
        for (Episode e : lib.downloads()) if (Store.key(e.feedUrl).equals(Store.key(feed)) && !lib.isSaved(e.audioUrl) && (all || e.auto && !wanted.contains(e.audioUrl) && store.position(e.audioUrl) <= 0)) mine.add(e);
        Collections.sort(mine, (a, b) -> Long.compare(b.pubMillis, a.pubMillis));
        for (int i = keep; i < mine.size(); i++) if (!Rows.isCurrent(mine.get(i))) out.add(mine.get(i));
        return out;
    }

    // ---- background check every few hours ----

    static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        long every = new Library(c).checkHours() * 60L * 60 * 1000;
        for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == 7 && j.getIntervalMillis() == every) return;
        js.schedule(new JobInfo.Builder(7, new ComponentName(c, Feeds.class))
                .setPeriodic(every).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
    }

    @Override public boolean onStartJob(final JobParameters params) {
        new Thread(() -> {
            try {
                if (Sync.due(this)) try { Sync.run(this); } catch (Exception ignored) { }
                Net.MAIN.post(PlayerService::dropIfNotAllowed);
                Titles.refresh(this);
                Update.checkInBackground(this);
                List<Episode> fresh = check(this);
                Library lib = new Library(this);
                Store store = new Store(this);
                lib.join("untold", fresh);                    // struck off only once they are told
                List<Episode> tell = new ArrayList<>(fresh);
                Set<String> once = new HashSet<>();
                for (Episode e : fresh) once.add(e.audioUrl);
                for (Episode e : lib.untold()) if (once.add(e.audioUrl) && store.isMine(e.feedUrl) && store.isAllowed(e.feedUrl) && !store.played(e.audioUrl) && store.position(e.audioUrl) <= 0 && e.pubMillis > System.currentTimeMillis() - 3 * 86_400_000L) tell.add(e);
                if (lib.newEpisodeAlerts()) notifyNew(tell);
                lib.setUntold(new ArrayList<Episode>());
            } catch (Throwable ignored) {
            }
            jobFinished(params, false);
        }, "feeds-job").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return true; }

    /** Takes back what was announced about shows that have been taken off the list or blocked. */
    static void takeBack(Context c) {
        BrowseService.changed();
        NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        Store store = new Store(c);
        try {
            for (android.service.notification.StatusBarNotification n : nm.getActiveNotifications()) {
                String feed = n.getNotification().extras.getString("feed");
                if (feed != null && !store.isAllowed(feed)) nm.cancel(n.getId());
            }
        } catch (RuntimeException ignored) {            // some phones refuse
        }
    }

    /** One notification per show, with its artwork and buttons to play or queue the newest episode. */
    @SuppressWarnings("deprecation")
    private void notifyNew(List<Episode> fresh) {
        Library lib = new Library(this);
        java.util.LinkedHashMap<String, List<Episode>> byShow = new java.util.LinkedHashMap<>();
        Store store = new Store(this);
        for (Episode e : fresh) if (lib.alertsFor(e.feedUrl) && store.isAllowed(e.feedUrl)) {
            String k = Store.key(e.feedUrl);
            if (!byShow.containsKey(k)) byShow.put(k, new ArrayList<Episode>());
            byShow.get(k).add(e);
        }
        if (byShow.isEmpty()) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        boolean channels = android.os.Build.VERSION.SDK_INT >= 26;
        if (channels) nm.createNotificationChannel(new android.app.NotificationChannel(CHANNEL, "New episodes", NotificationManager.IMPORTANCE_DEFAULT));
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE, n = 0;
        for (List<Episode> l : byShow.values()) {
            if (++n > 6) {
                int more = byShow.size() - 6;
                Notification.Builder b = channels ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
                nm.notify(999, b.setSmallIcon(R.drawable.ic_podcasts).setColor(Ui.ACCENT).setAutoCancel(true).setGroup("new").setContentTitle("New episodes")
                        .setContentText("And " + Ui.count(more, "more show") + " with something new")
                        .setContentIntent(PendingIntent.getActivity(this, 999, new Intent(this, EpisodeListActivity.class).putExtra("mode", EpisodeListActivity.NEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)).build());
                break;
            }
            Episode e = l.get(0);
            int id = 1000 + (Store.key(e.feedUrl).hashCode() & 0xffff);
            Notification.InboxStyle in = new Notification.InboxStyle();
            for (int i = 0; i < Math.min(5, l.size()); i++) in.addLine(l.get(i).title);
            Notification.Builder b = channels ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
            b.setSmallIcon(R.drawable.ic_podcasts).setContentTitle(e.showTitle).setContentText(l.size() == 1 ? e.title : l.size() + " new episodes")
                    .setStyle(l.size() == 1 ? new Notification.BigTextStyle().bigText(e.title) : in)
                    .setAutoCancel(true).setColor(Ui.ACCENT).setGroup("new")
                    .setContentIntent(PendingIntent.getActivity(this, id, new Intent(this, EpisodesActivity.class).putExtra("feed", e.feedUrl).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags));
            try { b.setLargeIcon(ImageLoader.fetch(this, e.art(), 240)); } catch (Throwable ignored) { }
            android.os.Bundle of = new android.os.Bundle();
            of.putString("feed", e.feedUrl);
            b.addExtras(of);
            String json = e.brief().toJson().toString();
            Intent play = new Intent(this, PlayerService.class).setAction(PlayerService.ACTION_PLAY).putExtra("episode", json).putExtra("clear", id);
            Intent queue = new Intent(this, PlayerService.class).setAction(PlayerService.ACTION_QUEUE).putExtra("episode", json).putExtra("clear", id);
            b.addAction(R.drawable.ic_play_arrow_fill, "Play", channels ? PendingIntent.getForegroundService(this, id, play, flags) : PendingIntent.getService(this, id, play, flags));
            b.addAction(R.drawable.ic_playlist_add, "Up Next", PendingIntent.getService(this, id + 100000, queue, flags));
            nm.notify(id, b.build());
        }
    }
}
