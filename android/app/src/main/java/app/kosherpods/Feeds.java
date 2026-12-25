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
    private static final int PER_SHOW = 4, MAX = 80;
    private static final String CHANNEL = "new_episodes";
    static volatile boolean running;

    static boolean due(Context c) { return System.currentTimeMillis() - new Library(c).lastFeedCheck() > EVERY_MS; }

    /** Refreshes in the background; then runs on the main thread when finished. */
    static void refresh(Context c, final Runnable then) {
        final Context app = c.getApplicationContext();
        if (running) return;
        running = true;
        new Thread(() -> {
            try { check(app); } catch (Throwable ignored) { }
            running = false;
            Net.MAIN.post(then);
        }, "feeds").start();
    }

    /** Blocking. Returns episodes that weren't known before. */
    static List<Episode> check(final Context c) throws Exception {
        final Store store = new Store(c);
        final Library lib = new Library(c);
        List<Episode> old = lib.latest();
        // first run after an update: what the list already shows isn't new
        for (Episode e : old) if (lib.newestSeen(e.feedUrl) == 0) lib.setNewestSeen(e.feedUrl, e.pubMillis);
        final List<Episode> fresh = Collections.synchronizedList(new ArrayList<Episode>());
        final List<Episode> found = Collections.synchronizedList(new ArrayList<Episode>());
        final Set<String> ok = Collections.synchronizedSet(new HashSet<String>());
        ExecutorService pool = Executors.newFixedThreadPool(3);
        for (final Show s : store.myShows()) pool.execute(() -> {
            try {
                FeedParser.Feed f = FeedParser.load(c, s.feedUrl);
                if (s.imageUrl.isEmpty()) store.updateMeta(s.feedUrl, "", "", f.imageUrl);
                for (int i = 0; !f.fromCache && i < Math.min(PER_SHOW, f.episodes.size()); i++) found.add(f.episodes.get(i).withShow(s).brief());
                if (!f.fromCache) ok.add(s.key());
                else return;
                long seen = lib.newestSeen(s.feedUrl), newest = seen;
                for (Episode e : f.episodes) {
                    if (e.pubMillis <= seen) break;                       // newest first
                    newest = Math.max(newest, e.pubMillis);
                    if (seen > 0 && !store.played(e.audioUrl) && fresh.size() < 60) fresh.add(e.withShow(s));
                }
                if (newest > seen) lib.setNewestSeen(s.feedUrl, Math.min(newest, System.currentTimeMillis()));
            } catch (Throwable ignored) {
            }
        });
        pool.shutdown();
        pool.awaitTermination(4, TimeUnit.MINUTES);
        // keep what we knew about shows that couldn't be reached
        for (Episode e : old) if (!ok.contains(Store.key(e.feedUrl)) && store.isMine(e.feedUrl)) found.add(e);
        List<Episode> all = new ArrayList<>(found);
        Collections.sort(all, (a, b) -> Long.compare(b.pubMillis, a.pubMillis));
        if (all.size() > MAX) all = new ArrayList<>(all.subList(0, MAX));
        lib.setLatest(all);
        if (!ok.isEmpty()) lib.setLastFeedCheck(System.currentTimeMillis());
        List<Episode> out = new ArrayList<>(fresh);
        Collections.sort(out, (a, b) -> Long.compare(b.pubMillis, a.pubMillis));
        Set<String> trimmed = new HashSet<>();
        for (Episode e : out) if (lib.autoDownload(e.feedUrl) && Downloads.start(c, e) && trimmed.add(Store.key(e.feedUrl))) trim(c, e.feedUrl);
        return out;
    }

    /** Keeps only the newest downloads of a show, if a limit is set. Saved episodes always stay. */
    static void trim(Context c, String feed) {
        Library lib = new Library(c);
        int keep = lib.keepNewest(feed);
        if (keep <= 0) return;
        List<Episode> mine = new ArrayList<>();
        for (Episode e : lib.downloads()) if (Store.key(e.feedUrl).equals(Store.key(feed)) && !lib.isSaved(e.audioUrl)) mine.add(e);
        Collections.sort(mine, (a, b) -> Long.compare(b.pubMillis, a.pubMillis));
        for (int i = keep; i < mine.size(); i++) if (!Rows.isCurrent(mine.get(i))) Downloads.delete(c, mine.get(i).audioUrl);
    }

    // ---- background check every few hours ----

    static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == 7) return;
        js.schedule(new JobInfo.Builder(7, new ComponentName(c, Feeds.class))
                .setPeriodic(4L * 60 * 60 * 1000).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
    }

    @Override public boolean onStartJob(final JobParameters params) {
        new Thread(() -> {
            try {
                if (Sync.due(this)) try { Sync.run(this); } catch (Exception ignored) { }
                Net.MAIN.post(PlayerService::dropIfNotAllowed);
                List<Episode> fresh = check(this);
                if (new Library(this).newEpisodeAlerts()) notifyNew(fresh);
            } catch (Throwable ignored) {
            }
            jobFinished(params, false);
        }, "feeds-job").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return true; }

    /** One notification per show, with its artwork and buttons to play or queue the newest episode. */
    @SuppressWarnings("deprecation")
    private void notifyNew(List<Episode> fresh) {
        Library lib = new Library(this);
        java.util.LinkedHashMap<String, List<Episode>> byShow = new java.util.LinkedHashMap<>();
        for (Episode e : fresh) if (lib.alertsFor(e.feedUrl)) {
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
            if (++n > 6) break;
            Episode e = l.get(0);
            int id = 1000 + (Store.key(e.feedUrl).hashCode() & 0xffff);
            Notification.InboxStyle in = new Notification.InboxStyle();
            for (int i = 0; i < Math.min(5, l.size()); i++) in.addLine(l.get(i).title);
            Notification.Builder b = channels ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
            b.setSmallIcon(R.drawable.ic_podcasts).setContentTitle(e.showTitle).setContentText(l.size() == 1 ? e.title : l.size() + " new episodes")
                    .setStyle(l.size() == 1 ? new Notification.BigTextStyle().bigText(e.title) : in)
                    .setAutoCancel(true).setColor(Ui.ACCENT).setGroup("new").setOnlyAlertOnce(true)
                    .setContentIntent(PendingIntent.getActivity(this, id, new Intent(this, EpisodesActivity.class).putExtra("feed", e.feedUrl).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags));
            try { b.setLargeIcon(ImageLoader.fetch(this, e.art(), 240)); } catch (Throwable ignored) { }
            String json = e.brief().toJson().toString();
            Intent play = new Intent(this, PlayerService.class).setAction(PlayerService.ACTION_PLAY).putExtra("episode", json).putExtra("clear", id);
            Intent queue = new Intent(this, PlayerService.class).setAction(PlayerService.ACTION_QUEUE).putExtra("episode", json).putExtra("clear", id);
            b.addAction(R.drawable.ic_play_arrow_fill, "Play", channels ? PendingIntent.getForegroundService(this, id, play, flags) : PendingIntent.getService(this, id, play, flags));
            b.addAction(R.drawable.ic_playlist_add, "Up Next", PendingIntent.getService(this, id + 100000, queue, flags));
            nm.notify(id, b.build());
        }
    }
}
