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
        Set<String> known = new HashSet<>(), knownFeeds = new HashSet<>();
        for (Episode e : old) { known.add(e.audioUrl); knownFeeds.add(Store.key(e.feedUrl)); }
        final List<Episode> found = Collections.synchronizedList(new ArrayList<Episode>());
        final Set<String> ok = Collections.synchronizedSet(new HashSet<String>());
        ExecutorService pool = Executors.newFixedThreadPool(3);
        for (final Show s : store.myShows()) pool.execute(() -> {
            try {
                FeedParser.Feed f = FeedParser.load(c, s.feedUrl);
                if (s.imageUrl.isEmpty()) store.updateMeta(s.feedUrl, "", "", f.imageUrl);
                for (int i = 0; i < Math.min(PER_SHOW, f.episodes.size()); i++) found.add(f.episodes.get(i).withShow(s).brief());
                ok.add(s.key());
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
        List<Episode> fresh = new ArrayList<>();
        for (Episode e : all) if (!known.contains(e.audioUrl) && knownFeeds.contains(Store.key(e.feedUrl)) && !store.played(e.audioUrl)) {
            fresh.add(e);
            if (lib.autoDownload(e.feedUrl)) Downloads.start(c, e);
        }
        return fresh;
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
                List<Episode> fresh = check(this);
                if (new Library(this).newEpisodeAlerts()) notifyNew(fresh);
            } catch (Throwable ignored) {
            }
            jobFinished(params, false);
        }, "feeds-job").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return true; }

    @SuppressWarnings("deprecation")
    private void notifyNew(List<Episode> fresh) {
        if (fresh.isEmpty()) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new android.app.NotificationChannel(CHANNEL, "New episodes", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, CHANNEL);
        } else b = new Notification.Builder(this);
        Episode e = fresh.get(0);
        Notification.InboxStyle in = new Notification.InboxStyle();
        for (int i = 0; i < Math.min(5, fresh.size()); i++) in.addLine(fresh.get(i).showTitle + ": " + fresh.get(i).title);
        Intent open = fresh.size() == 1
                ? new Intent(this, EpisodesActivity.class).putExtra("feed", e.feedUrl)
                : new Intent(this, EpisodeListActivity.class).putExtra("mode", EpisodeListActivity.NEW);
        b.setSmallIcon(R.drawable.ic_podcasts)
                .setContentTitle(fresh.size() == 1 ? e.showTitle : fresh.size() + " new episodes")
                .setContentText(fresh.size() == 1 ? e.title : e.showTitle + " and more")
                .setStyle(in).setAutoCancel(true).setColor(Ui.ACCENT)
                .setContentIntent(PendingIntent.getActivity(this, 9, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        nm.notify(43, b.build());
    }
}
