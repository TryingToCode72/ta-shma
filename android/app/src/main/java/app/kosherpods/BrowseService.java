package app.kosherpods;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.media.MediaDescription;
import android.media.browse.MediaBrowser;
import android.media.session.MediaSession;
import android.os.Build;
import android.os.Bundle;
import android.service.media.MediaBrowserService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * What a car's screen and Android's own "carry on listening" card see of the app: the lists on Home and Library and the
 * followed shows. Only allowed shows are ever handed out, and only what was handed out here can be played from there.
 */
public class BrowseService extends MediaBrowserService {
    private static final String ROOT = "root", RECENT = "recent", GOING = "going", NEW = "new", QUEUE = "queue", DOWNLOADS = "downloads", SHOWS = "shows", SHOW = "show:", EPISODE = "ep:";
    private static final int MAX = 60, WITH_ART = 24;
    /** The episodes handed out lately, by address. */
    private static final Map<String, Episode> KNOWN = Collections.synchronizedMap(new LinkedHashMap<String, Episode>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Episode> e) { return size() > 600; }
    });
    private final ExecutorService work = Executors.newSingleThreadExecutor();

    @Override public void onCreate() {
        super.onCreate();
        open = this;
        setSessionToken(PlayerService.session(this).getSessionToken());
    }

    @Override public void onDestroy() { open = null; work.shutdown(); super.onDestroy(); }

    @Override public BrowserRoot onGetRoot(String who, int uid, Bundle hints) {
        if (!trusted(who, uid)) return null;
        boolean recent = hints != null && hints.getBoolean(BrowserRoot.EXTRA_RECENT);
        if (recent && new Library(this).history().isEmpty() && new Library(this).queue().isEmpty()) return null;           // nothing to carry on with
        Bundle b = new Bundle();
        b.putBoolean(BrowserRoot.EXTRA_RECENT, recent);
        return new BrowserRoot(recent ? RECENT : ROOT, b);
    }

    private static volatile BrowseService open;

    /** What a car's screen shows may be out of date. */
    static void changed() {
        Net.MAIN.post(() -> {
            BrowseService s = open;
            if (s != null) for (String l : new String[]{ROOT, GOING, NEW, QUEUE, DOWNLOADS, SHOWS}) s.notifyChildrenChanged(l);
        });
    }

    /** Android itself and its car app. Other apps have no business knowing what someone listens to. */
    private boolean trusted(String who, int uid) {
        if (uid == android.os.Process.SYSTEM_UID || uid == android.os.Process.myUid()) return true;
        try {
            ApplicationInfo i = getPackageManager().getApplicationInfo(who, 0);
            return i.uid == uid && (i.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                    || i.uid == uid && who.equals("com.google.android.projection.gearhead");
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    @Override public void onLoadChildren(final String of, final Result<List<MediaBrowser.MediaItem>> result) {
        result.detach();
        try {
            work.execute(() -> {
                List<MediaBrowser.MediaItem> out;
                try { out = children(of); } catch (Exception | OutOfMemoryError e) { out = new ArrayList<>(); }
                result.sendResult(out);
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {               // closing
            result.sendResult(new ArrayList<MediaBrowser.MediaItem>());
        }
    }

    private List<MediaBrowser.MediaItem> children(String of) throws Exception {
        final Store store = new Store(this);
        final Library lib = new Library(this);
        List<MediaBrowser.MediaItem> out = new ArrayList<>();
        if (of.equals(ROOT)) {
            out.add(folder(GOING, "Continue listening", R.drawable.ic_history));
            out.add(folder(NEW, "New episodes", R.drawable.ic_podcasts));
            out.add(folder(SHOWS, "Your shows", R.drawable.ic_format_list_bulleted));
            out.add(folder(QUEUE, "Up Next", R.drawable.ic_playlist_play));
            if (!lib.downloads().isEmpty()) out.add(folder(DOWNLOADS, "Downloads", R.drawable.ic_download_done_fill));
        } else if (of.equals(SHOWS)) {
            for (Show s : store.myShows()) out.add(new MediaBrowser.MediaItem(new MediaDescription.Builder().setMediaId(SHOW + s.key()).setTitle(s.name()).setSubtitle(Rows.host(s))
                    .setIconBitmap(out.size() < WITH_ART ? art(s.imageUrl, 120) : null).build(), MediaBrowser.MediaItem.FLAG_BROWSABLE));
        } else {
            List<Episode> l = new ArrayList<>();
            if (of.equals(RECENT)) { Episode e = last(store, lib); if (e != null) l.add(e); }
            else if (of.equals(GOING)) l = HomeTab.unfinished(store, lib, MAX);
            else if (of.equals(NEW)) l = lib.latest();
            else if (of.equals(QUEUE)) l = lib.queue();
            else if (of.equals(DOWNLOADS)) l = lib.downloads();
            else if (of.startsWith(SHOW)) {
                Show s = store.find(of.substring(SHOW.length()));
                if (s != null) for (Episode e : FeedParser.load(this, s.feedUrl).episodes) { if (l.size() == MAX) break; l.add(e.withShow(s)); }
            }
            Map<String, Bitmap> seen = new java.util.HashMap<>();
            for (Episode e : l) {
                if (out.size() == MAX) break;
                if (!store.isAllowed(e.feedUrl) || of.equals(NEW) && store.played(e.audioUrl)) continue;
                KNOWN.put(e.audioUrl, e.brief());
                Bitmap b = seen.get(e.art());
                if (b == null && !seen.containsKey(e.art()) && seen.size() < WITH_ART) seen.put(e.art(), b = art(e.art(), of.equals(RECENT) ? 420 : 120));
                out.add(new MediaBrowser.MediaItem(new MediaDescription.Builder().setMediaId(EPISODE + e.audioUrl).setTitle(e.title).setSubtitle(e.showTitle).setIconBitmap(b).setExtras(heard(store, e)).build(), MediaBrowser.MediaItem.FLAG_PLAYABLE));
            }
        }
        return out;
    }

    /** How far they got, for the line under the title. */
    private static Bundle heard(Store store, Episode e) {
        long d = e.durationMs();
        boolean done = store.played(e.audioUrl);
        double f = done ? 1 : d <= 0 ? 0 : Math.min(1, store.position(e.audioUrl) / (double) d);
        Bundle b = new Bundle();
        b.putInt("android.media.extra.PLAYBACK_STATUS", done ? 2 : f > 0 ? 1 : 0);
        b.putDouble("androidx.media.MediaItem.Extras.COMPLETION_PERCENTAGE", f);
        return b;
    }

    private MediaBrowser.MediaItem folder(String id, String name, int icon) {
        return new MediaBrowser.MediaItem(new MediaDescription.Builder().setMediaId(id).setTitle(name)
                .setIconUri(android.net.Uri.parse("android.resource://" + getPackageName() + "/drawable/" + getResources().getResourceEntryName(icon))).build(), MediaBrowser.MediaItem.FLAG_BROWSABLE);
    }

    private Bitmap art(String url, int px) {
        try { return url.isEmpty() ? null : ImageLoader.fetch(getApplicationContext(), url, px); } catch (Exception | OutOfMemoryError e) { return null; }
    }

    /** As the mini player offers it. */
    private static Episode last(Store store, Library lib) {
        List<Episode> h = lib.history();
        Episode e = h.isEmpty() ? null : h.get(0);
        if (e != null && !store.played(e.audioUrl) && store.isAllowed(e.feedUrl)) return e;
        for (Episode q : lib.queue()) if (store.isAllowed(q.feedUrl)) return q;
        return null;
    }

    // ---- asked for from the car or the card ----

    static void play(Context c, String id) {
        Episode e = id == null || !id.startsWith(EPISODE) ? null : KNOWN.get(id.substring(EPISODE.length()));
        asked++;
        if (e == null && id != null) {                          // the car still shows a list from before the app was restarted
            Library lib = new Library(c);
            for (List<Episode> l : java.util.Arrays.asList(lib.queue(), lib.latest(), lib.history(), lib.downloads(), lib.nextUp())) for (Episode x : l) if (e == null && id.equals(EPISODE + x.audioUrl)) e = x;
        }
        if (e != null && new Store(c).isAllowed(e.feedUrl)) start(c, e); else if (id == null) start(c, null);
    }

    /** "Play Halacha Headlines": the newest episode of the best match, their own shows first. */
    private static int asked;

    static void search(final Context c, final String words) {
        final int mine = ++asked;
        if (words == null || words.trim().isEmpty()) { start(c, null); return; }
        final Context app = c.getApplicationContext();
        Net.async(() -> {
            Store store = new Store(app);
            List<Show> l = Search.shows(store.myShows(), words);
            if (l.isEmpty()) l = Search.shows(store.shows(), words);
            if (l.isEmpty()) { List<Episode> hit = EpisodeIndex.find(app, store, words, 1); return hit.isEmpty() ? null : hit.get(0); }
            List<Episode> in = FeedParser.load(app, l.get(0).feedUrl).episodes;
            return in.isEmpty() ? null : in.get(0).withShow(l.get(0));
        }, (e, x) -> { if (e != null && mine == asked) start(app, e); });
    }

    /** null: carry on with the last one. */
    static void start(Context c, Episode e) {
        Intent i = new Intent(c, PlayerService.class).setAction(e == null ? PlayerService.ACTION_LAST : PlayerService.ACTION_PLAY);
        if (e != null) i.putExtra("episode", e.brief().toJson().toString());
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (RuntimeException ignored) {          // Android may refuse from the background
        }
    }
}
