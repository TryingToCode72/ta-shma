package app.kosherpods;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioAttributes;
import android.media.AudioManager;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Metadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.extractor.metadata.id3.ChapterFrame;
import androidx.media3.extractor.metadata.id3.Id3Frame;
import androidx.media3.extractor.metadata.id3.TextInformationFrame;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Plays one episode at a time in the foreground. Refuses anything whose feed
 * is not on the allowlist.
 */
public class PlayerService extends Service {
    static final String ACTION_PLAY = "app.kosherpods.PLAY";
    static final String ACTION_TOGGLE = "app.kosherpods.TOGGLE";
    static final String ACTION_STOP = "app.kosherpods.STOP";
    static final String ACTION_SKIP = "app.kosherpods.SKIP";
    static final String ACTION_BACK = "app.kosherpods.BACK";
    /** From a new-episode notification: add the "episode" extra to Up Next. */
    static final String ACTION_QUEUE = "app.kosherpods.QUEUE";
    /** From a headset's Play button when the app isn't running: carry on with the last episode. */
    static final String ACTION_LAST = "app.kosherpods.LAST";

    /** From the home-screen widget: play or pause, also when the app isn't running. */
    static final String ACTION_WIDGET = "app.kosherpods.WIDGET";

    private static final int NOTIF_ID = 42;
    private static final String CHANNEL = "playback";

    interface Listener { void onStateChanged(); }

    private static PlayerService instance;
    private static final List<Listener> LISTENERS = new ArrayList<>();

    // pending request carried from the activity
    static Show pendingShow;
    static Episode pendingEpisode;

    static PlayerService get() { return instance; }

    static void addListener(Listener l) { if (!LISTENERS.contains(l)) LISTENERS.add(l); }

    static void removeListener(Listener l) { LISTENERS.remove(l); }

    /** One episode that may use mobile data although that is switched off, and one that waits as long as it takes for a connection. */
    static volatile String anyway = "", patient = "";

    static final String MOBILE_OFF = "Mobile data is off for playing";

    /** Would playing this need mobile data that is switched off? */
    boolean blocked() { return episode != null && !local && !episode.audioUrl.equals(anyway) && Downloads.online(this) && !Downloads.canStream(this); }

    /** What went wrong, for the screen; null when nothing did. */
    String trouble() { return error; }

    /** Mobile data was switched off for playing: that goes for what plays now too. */
    static void mobileChanged() {
        PlayerService s = instance;
        if (s == null || !s.blocked() || s.mp == null || !s.prepared && !s.preparing) return;
        s.savePosition();
        s.prepared = false;
        s.handler.removeCallbacks(s.saver);
        s.mp.stop();
        s.mobileOff();
    }

    /** "Mark as played" was taken back, or it was marked unplayed, while it is loaded. */
    void unmark(int at) {
        if (finished) {                          // not when it is being heard a second time
            finished = false;
            outroDone = false;
            wantPlay = false;
            if (mp != null && prepared) {
                mp.pause();                      // at the end it still means to play, and would start aloud
                if (local && Downloads.local(this, episode.audioUrl) == null) prepared = false;          // its file went with it: Play opens it again
                else mp.seekTo(Math.max(0, at));
            }
        }
        notifyListeners();
    }

    /** The audio of what is loaded moved to another address: go on under the new one. */
    static void renamed(java.util.Map<String, String> to) {
        PlayerService s = instance;
        if (s == null) return;
        for (Episode e : s.later) if (to.containsKey(e.audioUrl)) e.audioUrl = to.get(e.audioUrl);
        String n = s.episode == null ? null : to.get(s.episode.audioUrl);
        if (n == null) return;
        // the store has carried its place over already; only what plays now knows better
        boolean live = s.prepared && s.mp != null && !s.finished;
        s.episode.audioUrl = n;
        if (live) s.savePosition();
        if (to.containsKey(anyway)) anyway = n;
        if (to.containsKey(patient)) patient = n;
        s.notifyListeners();
    }

    static void play(Context c, Show show, Episode ep) {
        if (!new Store(c).isAllowed(show.feedUrl)) {
            Ui.toast(c, "That show is not on your allowed list.");
            return;
        }
        if (ep.feedUrl.isEmpty()) ep.withShow(show);
        pendingShow = show;
        pendingEpisode = ep;
        Intent i = new Intent(c, PlayerService.class).setAction(ACTION_PLAY);
        c.startService(i);
    }

    /** Stops a show that was taken off the list while it was playing. Main thread. */
    static void dropIfNotAllowed() {
        PlayerService s = instance;
        if (s != null && s.show != null && !s.store.isAllowed(s.show.feedUrl)) s.stopPlayback();
    }

    private ExoPlayer mp;
    /** Chapter marks read from the episode's ID3 tags: start ms and title. */
    private android.graphics.Bitmap artwork;      // for the notification and lock screen
    private int heardSeconds;
    private boolean finished;
    private boolean readId3;                       // chapters come from the audio file, not the notes
    static final class Chapter { final long startMs; final String title; Chapter(long s, String t) { startMs = s; title = t; } }
    private final List<Chapter> chapters = new ArrayList<>();
    private Show show;
    private Episode episode;
    private boolean prepared;
    private boolean preparing;
    private boolean wantPlay;        // start as soon as it's loaded; Pause while loading clears it
    private boolean outroDone;
    private boolean local;           // playing a downloaded file
    private long waitingSince;       // connection lost: when we began waiting for it, 0 = not waiting
    private List<Episode> later = new ArrayList<>();      // what follows in the same show
    private boolean inOrder;         // later holds the ones that come after, not the ones before
    private String error;
    private boolean byItself;        // this episode was started by the one before it ending
    private final List<Episode> skipped = new ArrayList<>();         // taken from Up Next, but their host had trouble: they go to its end
    private void putBack() { for (Episode x : skipped) if (!(episode != null && episode.audioUrl.equals(x.audioUrl)) && !lib.inQueue(x.audioUrl) && !store.played(x.audioUrl)) lib.enqueue(x, false); skipped.clear(); }
    private boolean fromQueue;
    private int misses;              // episodes in a row that wouldn't play
    private float speed = 1.0f;
    private Store store;
    private Library lib;
    private android.media.audiofx.LoudnessEnhancer enhancer;
    private long sleepAt;            // wall-clock ms when the sleep timer fires, 0 = off
    private boolean sleepAtEnd;      // pause at the end of this episode
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            tick();
            handler.postDelayed(this, 1000);
        }
    };
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** One for as long as the app lives: the car and the "carry on" card hold on to it while nothing plays. */
    private static android.media.session.MediaSession session;

    /** Main thread. */
    static android.media.session.MediaSession session(Context c) {
        if (session != null) return session;
        final Context app = c.getApplicationContext();
        // hardware media keys (keypad, wired/Bluetooth headset buttons)
        session = new android.media.session.MediaSession(app, "TaShma");
        session.setCallback(new android.media.session.MediaSession.Callback() {
            private boolean off() { return instance == null; }
            @Override public void onPlay() { if (off()) BrowseService.start(app, null); else instance.keepGoing(); }
            @Override public void onPause() { if (!off()) instance.pause(); }
            @Override public void onStop() { if (!off()) instance.stopPlayback(); }
            @Override public void onFastForward() { if (!off()) instance.skipForward(); }
            @Override public void onRewind() { if (!off()) instance.skipBack(); }
            @Override public void onSeekTo(long pos) { if (!off()) instance.seekTo((int) pos); }
            @Override public void onSkipToNext() { if (!off()) instance.nextButton(); }
            @Override public void onSkipToPrevious() { if (!off()) instance.skipBack(); }
            @Override public void onPlayFromMediaId(String id, android.os.Bundle extras) { BrowseService.play(app, id); }
            @Override public void onPlayFromSearch(String words, android.os.Bundle extras) { BrowseService.search(app, words); }
            /** Next and Previous come here directly: the system only passes them on when it may also draw them over the 15 and 30 second buttons. */
            @Override public boolean onMediaButtonEvent(Intent i) {
                PlayerService s = instance;
                if (s == null) { new HeadsetReceiver().onReceive(app, i); return true; }
                return s.mediaButton(i) || super.onMediaButtonEvent(i);
            }
            @Override public void onCustomAction(String action, android.os.Bundle extras) {
                if (off()) return;
                if (ACTION_BACK.equals(action)) instance.skipBack();
                else if (ACTION_SKIP.equals(action)) instance.skipForward();
            }
        });
        session.setFlags(android.media.session.MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                | android.media.session.MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setMediaButtonReceiver(PendingIntent.getBroadcast(app, 8, new Intent(Intent.ACTION_MEDIA_BUTTON).setClass(app, HeadsetReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)));
        session.setPlaybackState(new android.media.session.PlaybackState.Builder()
                .setActions(CAN).setState(android.media.session.PlaybackState.STATE_NONE, 0, 0f).build());
        return session;
    }

    private static final long CAN = android.media.session.PlaybackState.ACTION_PLAY | android.media.session.PlaybackState.ACTION_PAUSE
            | android.media.session.PlaybackState.ACTION_PLAY_PAUSE | android.media.session.PlaybackState.ACTION_STOP
            | android.media.session.PlaybackState.ACTION_SEEK_TO | android.media.session.PlaybackState.ACTION_FAST_FORWARD | android.media.session.PlaybackState.ACTION_REWIND
            | android.media.session.PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | android.media.session.PlaybackState.ACTION_PLAY_FROM_SEARCH;

    /** False: leave it to Android. */
    private boolean mediaButton(Intent i) {
        @SuppressWarnings("deprecation") android.view.KeyEvent k = i.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
        int code = k == null ? 0 : k.getKeyCode();
        boolean down = k != null && k.getAction() == android.view.KeyEvent.ACTION_DOWN && k.getRepeatCount() == 0;
        if (code == android.view.KeyEvent.KEYCODE_MEDIA_NEXT) { if (down) nextButton(); return true; }
        if (code == android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS) { if (down) skipBack(); return true; }
        if (code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {               // the system would only send Play while it loads
            if (down) { if (wantPlay && (isPlaying() || isPreparing())) pause(); else keepGoing(); }
            return true;
        }
        if (code == android.view.KeyEvent.KEYCODE_HEADSETHOOK) {                  // one press: play or pause; two: next
            if (!down) return true;
            if (hookPending) { hookPending = false; handler.removeCallbacks(hook); nextButton(); }
            else { hookPending = true; handler.postDelayed(hook, 350); }
            return true;
        }
        return false;
    }


    private static boolean watching;

    private final Runnable saver = new Runnable() {
        @Override public void run() {
            if (mp != null && prepared && episode != null && !finished) store.setPlace(episode.audioUrl, (int) mp.getCurrentPosition());
            if (heardSeconds >= 60) countListening();
            if (isPlaying()) Awake.playing(PlayerService.this);
            handler.postDelayed(this, 5000);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        store = new Store(this);
        lib = new Library(this);
        handler.post(ticker);
        if (!watching) {
            watching = true;
            final Thread.UncaughtExceptionHandler then = Thread.getDefaultUncaughtExceptionHandler();
            final Context app = getApplicationContext();
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> { try { Awake.crashed(app); } catch (Throwable ignored) { } if (then != null) then.uncaughtException(t, e); });
        }
        createChannel(this);
        session(this).setActive(true);
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (intent != null && intent.hasExtra("clear"))
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(intent.getIntExtra("clear", 0));
        Episode given = given(intent);
        if (ACTION_QUEUE.equals(action)) {
            if (given != null && store.isAllowed(given.feedUrl)) { lib.enqueue(given, false); Downloads.queue(this); android.widget.Toast.makeText(this, "Added to Up Next", android.widget.Toast.LENGTH_SHORT).show(); }
        } else if (ACTION_PLAY.equals(action) && given != null || ACTION_LAST.equals(action) || ACTION_WIDGET.equals(action)) {
            // started from outside the app, so Android wants the notification up at once, whatever happens next
            startForeground(NOTIF_ID, buildNotification());
            if (ACTION_WIDGET.equals(action) && episode != null) { toggle(); return START_NOT_STICKY; }
            if (ACTION_LAST.equals(action) && episode != null) { keepGoing(); return START_NOT_STICKY; }
            Episode e = given != null ? given : last();
            Show s = e == null ? null : store.find(e.feedUrl);
            if (s != null) start(s, e);
            else if (show == null) stopForeground(true);
        } else
        if (ACTION_PLAY.equals(action) && pendingShow != null && pendingEpisode != null) {
            Show s = pendingShow;
            Episode e = pendingEpisode;
            pendingShow = null;
            pendingEpisode = null;
            start(s, e);
        } else if (ACTION_TOGGLE.equals(action)) {
            toggle();
        } else if (ACTION_SKIP.equals(action)) {
            skipForward();
        } else if (ACTION_BACK.equals(action)) {
            skipBack();
        } else if (ACTION_STOP.equals(action)) {
            stopPlayback();
        }
        if (mp == null && show == null) stopSelf();
        return START_NOT_STICKY;
    }

    /** What a bare Play button carries on with: the last episode, or what's queued once that is finished. */
    private Episode last() {
        List<Episode> h = lib.history();
        Episode e = h.isEmpty() || !store.isAllowed(h.get(0).feedUrl) ? null : h.get(0);
        Episode next = e == null || store.played(e.audioUrl) ? upNext() : null;
        return next != null ? next : e;
    }

    private boolean hookPending;
    private final Runnable hook = () -> { hookPending = false; toggle(); };

    private void nextButton() { if (lib.nextButtonSkips() || !next()) skipForward(); }

    /** Plays whatever comes after this episode. False if there is nothing. */
    boolean next() {
        Episode e = following();
        Show s = e == null ? null : store.find(e.feedUrl);
        if (s == null) return false;
        start(s, e);
        return true;
    }

    /** What comes next: Up Next first, then this show. */
    Episode following() { Episode e = upNext(); return e != null ? e : nextInShow(); }

    /** First episode in Up Next that can play now. Without a connection that means a downloaded one, if there is any. */
    private Episode upNext() {
        List<Episode> q = new ArrayList<>();
        for (Episode e : lib.queue()) if (store.isAllowed(e.feedUrl) && !isLoaded(e)) q.add(e);
        return playable(q);
    }

    private boolean isLoaded(Episode e) { return episode != null && episode.audioUrl.equals(e.audioUrl); }

    private Episode playable(List<Episode> l) {
        if (l.isEmpty()) return null;
        if (Downloads.canStream(this)) return l.get(0);
        for (Episode e : l) if (Downloads.local(this, e.audioUrl) != null) return e;
        return Downloads.online(this) ? null : l.get(0);         // without any connection the first one can wait for it; on mobile data that is switched off it can't
    }

    /** Keeps the phone awake while an episode loads or a lost connection is retried with the screen off. */
    private PowerManager.WakeLock awake;

    private void stayAwake(boolean on) {
        if (awake == null) {
            awake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tashma:loading");
            awake.setReferenceCounted(false);
        }
        if (on) awake.acquire(11 * 60_000L); else if (awake.isHeld()) awake.release();
    }

    private void countListening() {
        if (heardSeconds > 0 && show != null) lib.addListening(heardSeconds, show.feedUrl);
        heardSeconds = 0;
    }

    private static Episode given(Intent i) {
        String json = i == null ? null : i.getStringExtra("episode");
        try { return json == null ? null : Episode.fromJson(new org.json.JSONObject(json)); } catch (org.json.JSONException e) { return null; }
    }

    private void start(Show s, Episode given) {
        if (!store.isAllowed(s.feedUrl)) { stopPlayback(); return; }
        leave(given.audioUrl);
        final Episode e = Episode.fromJson(given.toJson());          // its own copy: the lists hold on to theirs, and this one's address may change
        countListening();
        release();
        stayAwake(true);
        lib.setDropped(e.audioUrl, false);
        byItself = false;
        show = s;
        episode = e;
        prepared = false;
        preparing = true;
        wantPlay = true;
        finished = false;
        outroDone = false;
        waitingSince = 0;
        later = new ArrayList<>();
        error = null;
        speed = lib.speedFor(s.feedUrl);
        lastHeard = store.leftAt(e.audioUrl);
        if (lastHeard == 0) for (Episode h : lib.history()) if (h.audioUrl.equals(e.audioUrl)) lastHeard = h.heardAt;
        lib.addHistory(e);
        lib.setNextUp(e.feedUrl, null);
        fromQueue = lib.inQueue(e.audioUrl);
        lib.dequeue(e.audioUrl);
        loadArtwork(e);
        startForeground(NOTIF_ID, buildNotification());
        Downloads.queue(this);
        chapters.clear();
        readId3 = false;
        chapters.addAll(notesChapters(e.description));
        lookUp(s, e);
        mp = new ExoPlayer.Builder(this)
                .setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
                // many feeds send http addresses on to https ones, which isn't followed unless asked for
                .setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(new androidx.media3.datasource.ResolvingDataSource.Factory(
                        new androidx.media3.datasource.DefaultDataSource.Factory(this,
                                new androidx.media3.datasource.DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setUserAgent("TaShma/1.0 (Android podcast player)")),
                        spec -> { if (blocked()) throw new java.io.IOException(MOBILE_OFF); return spec; })))       // Wi-Fi was lost while playing
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .setLoadControl(new androidx.media3.exoplayer.DefaultLoadControl.Builder()     // a good few minutes ahead, for tunnels and lifts
                        .setBufferDurationsMs(120_000, 420_000, 1500, 3000).build())
                .setSeekBackIncrementMs(lib.skipBackSec() * 1000L)
                .setSeekForwardIncrementMs(lib.skipFwdSec() * 1000L)
                .build();
        mp.setSkipSilenceEnabled(trimSilence());
        mp.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY && !prepared) {
                    prepared = true;
                    preparing = false;
                    misses = 0;
                    if (!skipped.isEmpty()) putBack();
                    long d = mp.getDuration();
                    int pos = store.position(episode.audioUrl);
                    int intro = lib.introSec(show.feedUrl) * 1000;
                    int outro = lib.outroSec(show.feedUrl) * 1000;
                    stayAwake(false);
                    if (pos > 0 && (d <= 0 || pos < d - 5000 - outro)) mp.seekTo(Math.max(0, pos - stepBack(lastHeard)));
                    else if (intro > 0 && (d <= 0 || intro < d)) mp.seekTo(intro);
                    lastHeard = pausedAt = 0;             // once: this comes again after every lost connection
                    setupBoost();
                    waitingSince = 0;
                    error = null;
                    if (wantPlay) resume();
                    else { applySpeed(); updateNotification(); notifyListeners(); }
                } else if (state == Player.STATE_ENDED) {
                    finishEpisode();
                } else {
                    notifyListeners();
                }
            }
            /** Headphones pulled out, or another app took the sound for good: the player has paused itself. */
            @Override public void onPlayWhenReadyChanged(boolean on, int why) {
                if (on || why != Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY && why != Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) return;
                pausedAt = System.currentTimeMillis();
                wantPlay = false;
                stayAwake(false);
                savePosition();
                countListening();
                handler.removeCallbacks(saver);
                handler.removeCallbacks(idle);
                if (Build.VERSION.SDK_INT < 31) handler.postDelayed(idle, 10 * 60_000L);
                updateNotification();
                notifyListeners();
            }
            @Override public void onIsPlayingChanged(boolean playing) {
                updateNotification();
                notifyListeners();
            }
            @Override public void onAudioSessionIdChanged(int id) { setupBoost(); }
            @Override public void onPlayerError(PlaybackException ex) {
                boolean network = ex.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED || ex.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT;
                savePosition();
                boolean was = wantPlay && (preparing || mp != null && mp.getPlayWhenReady());
                preparing = false;
                prepared = false;
                handler.removeCallbacks(saver);
                if (local && Downloads.local(PlayerService.this, episode.audioUrl) == null) { start(show, episode); return; }      // its file was deleted meanwhile: stream it
                boolean unreadable = ex.errorCode / 1000 == 3 || ex.errorCode == 2000 || ex.errorCode == 2005 || ex.errorCode == 2008;            // not a decoder or the speaker giving up
                if (local && unreadable && Downloads.canStream(PlayerService.this)) {       // the file is damaged
                    Downloads.delete(PlayerService.this, episode.audioUrl);
                    start(show, episode);                         // from the internet, then
                    return;
                }
                if (blocked()) { mobileOff(); return; }
                boolean auto = byItself;
                if (!network && auto && misses < 3 && Downloads.online(PlayerService.this)) {       // nobody may be looking: a dead episode must not end the listening
                    misses++;
                    Episode bad = episode;
                    int code = ex.getCause() instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException ? ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) ex.getCause()).responseCode : 0;
                    if (fromQueue && code != 0 && code != 404 && code != 410) skipped.add(bad);           // trouble that may pass
                    if (next()) { byItself = true; Ui.toast(PlayerService.this, "Skipped \u201c" + bad.title + "\u201d, which couldn't be played"); return; }
                }
                if (network && was && (waitingSince == 0 || System.currentTimeMillis() - waitingSince < 10 * 60_000L)) {
                    if (waitingSince == 0) waitingSince = System.currentTimeMillis();
                    error = null;
                    stayAwake(true);
                    handler.removeCallbacks(retry);
                    handler.postDelayed(retry, 5000);
                } else if (network && was && episode.audioUrl.equals(patient) && !Downloads.online(PlayerService.this)) {
                    stayAwake(false);
                    awaitNetwork();
                } else {
                    waitingSince = 0;
                    stayAwake(false);
                    putBack();
                    error = network || !Downloads.online(PlayerService.this) ? "Couldn't play. Check your connection and try again" : "This episode can't be played. Its file may have been removed";
                }
                updateNotification();
                notifyListeners();
            }
            @Override public void onMetadata(Metadata m) { if (!readId3) readChapters(m); }
            @Override public void onTracksChanged(androidx.media3.common.Tracks t) {              // where an MP3's own tags come in
                for (androidx.media3.common.Tracks.Group g : t.getGroups())
                    for (int i = 0; i < g.length; i++) if (!readId3 && g.getTrackFormat(i).metadata != null) readChapters(g.getTrackFormat(i).metadata);
            }
        });
        try {
            java.io.File file = Downloads.local(this, e.audioUrl);
            local = file != null;
            android.net.Uri uri = local ? android.net.Uri.fromFile(file) : android.net.Uri.parse(e.audioUrl);
            mp.setMediaItem(MediaItem.fromUri(uri));
            if (blocked()) { mobileOff(); return; }
            if (!e.restored) mp.prepare();           // one from a backup file waits until it is found in the feed
        } catch (Exception ex) {
            error = "This episode can't be played";
            preparing = false;
        }
        notifyListeners();
    }

    private void mobileOff() {
        preparing = false;
        wantPlay = false;
        waitingSince = 0;
        stayAwake(false);
        error = MOBILE_OFF;
        updateNotification();
        notifyListeners();
    }

    private android.net.ConnectivityManager.NetworkCallback back;

    /** The listener asked for this one as soon as there is a connection, however long that takes. */
    private void awaitNetwork() {
        if (back != null) return;
        back = new android.net.ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(android.net.Network n) {
                handler.post(() -> { if (back == null) return; dontAwait(); if (waitingSince > 0) { waitingSince = System.currentTimeMillis(); stayAwake(true); handler.removeCallbacks(retry); handler.postDelayed(retry, 2000); } });
            }
        };
        try {
            ((android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).registerNetworkCallback(
                    new android.net.NetworkRequest.Builder().addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), back);
        } catch (RuntimeException e) {
            back = null;
        }
    }

    private void dontAwait() {
        if (back == null) return;
        try { ((android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(back); } catch (RuntimeException ignored) { }
        back = null;
    }

    /** After losing the connection: try again every few seconds, from the same place. */
    private final Runnable retry = new Runnable() {
        @Override public void run() {
            if (mp == null || waitingSince == 0) return;
            if (blocked()) { mobileOff(); return; }
            preparing = true;
            mp.prepare();
            notifyListeners();
        }
    };

    boolean waiting() { return waitingSince > 0; }

    /** Reads the show's saved feed in the background: full notes, chapters, and what comes after this episode. */
    private void lookUp(final Show s, final Episode e) {
        final Context app = getApplicationContext();
        final boolean chosen = lib.oldestFirst(s.feedUrl);
        new Thread(() -> {
            Episode full = null;
            boolean read = false, order = false;
            final List<Episode> next = new ArrayList<>();
            List<Chapter> marks = new ArrayList<>();
            try {
                FeedParser.Feed f = FeedParser.cached(app, s.feedUrl);
                if (f == null) f = FeedParser.load(app, s.feedUrl);
                else if (e.restored) {                          // newer than the copy kept here?
                    boolean in = false;
                    for (Episode x : f.episodes) if (x.audioUrl.equals(e.audioUrl)) in = true;
                    if (!in) try { f = FeedParser.load(app, s.feedUrl); } catch (Exception ignored) { }
                }
                read = !f.episodes.isEmpty();
                boolean oldest = chosen || Series.inOrder(f.episodes);
                order = oldest;
                int at = -1;
                for (int i = 0; i < f.episodes.size(); i++) if (f.episodes.get(i).audioUrl.equals(e.audioUrl)) at = i;
                if (at >= 0) {
                    full = f.episodes.get(at);
                    for (int i = at + (oldest ? -1 : 1); i >= 0 && i < f.episodes.size() && next.size() < 30; i += oldest ? -1 : 1) next.add(f.episodes.get(i).withShow(s).brief());
                    marks = notesChapters(full.description);
                }
            } catch (Throwable ignored) {
            }
            final String refuse = !e.restored || full != null ? null : read ? "That episode isn't in the show's feed" : "Connect to the internet once to play this episode";
            final Episode found = full;
            final boolean goesOn = order;
            final List<Chapter> ch = marks;
            handler.post(() -> {
                if (episode != e) return;
                if (refuse != null) { stopPlayback(); Ui.toast(this, refuse); return; }      // came from a backup file, which anyone can edit
                if (e.restored) { e.restored = false; if (mp != null && !blocked()) mp.prepare(); }
                later = next;
                inOrder = goesOn;
                if (found != null && found.description.length() > e.description.length()) { e.description = found.description; e.cut = false; }
                if (found != null && e.link.isEmpty()) e.link = found.link;
                if (!readId3 && ch.size() > chapters.size()) { chapters.clear(); chapters.addAll(ch); }
                notifyListeners();
            });
            if (full == null || !marks.isEmpty() || full.chaptersUrl.isEmpty()) return;
            try {                                               // may take its time: nothing else waits for it
                final List<Chapter> more = fileChapters(app, full.chaptersUrl);
                handler.post(() -> { if (episode == e && !readId3 && more.size() > chapters.size()) { chapters.clear(); chapters.addAll(more); notifyListeners(); } });
            } catch (Throwable ignored) {
            }
        }, "lookup").start();
    }

    /** The podcast namespace's chapter file. */
    static List<Chapter> fileChapters(Context c, String url) throws Exception {
        java.io.File kept = Net.cacheFile(c, "chapters", url);
        byte[] d = Net.readFile(kept);
        long age = System.currentTimeMillis() - kept.lastModified();
        if (d != null && (age >= 0 && age < 86_400_000L || !Downloads.online(c))) return parseChapters(d);
        try {
            byte[] now = Net.get(url);
            List<Chapter> l = parseChapters(now);               // a sign-in page of some Wi-Fi must not take its place
            Net.writeFile(kept, now);
            return l;
        } catch (Exception e) {
            if (d == null) throw e;
            return parseChapters(d);
        }
    }

    private static List<Chapter> parseChapters(byte[] d) throws Exception {
        List<Chapter> out = new ArrayList<>();
        org.json.JSONArray a = new org.json.JSONObject(new String(d, "UTF-8")).getJSONArray("chapters");
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject o = a.getJSONObject(i);
            if (o.optBoolean("toc", true)) out.add(new Chapter((long) (o.getDouble("startTime") * 1000), o.optString("title", "Chapter " + (i + 1))));
        }
        return out;
    }

    /** The next unplayed episode of this show, for when Up Next is empty. Null if switched off or there is none. */
    Episode nextInShow() {
        if (!lib.keepPlaying()) return null;
        List<Episode> l = new ArrayList<>();
        for (Episode x : later) if (!store.played(x.audioUrl) && store.isAllowed(x.feedUrl)) l.add(x);
        return playable(l);
    }

    private void loadArtwork(final Episode e) {
        artwork = null;
        if (e.art().isEmpty()) return;
        final Context app = getApplicationContext();
        new Thread(() -> {
            try {
                final android.graphics.Bitmap b = ImageLoader.fetch(app, e.art(), 420);
                handler.post(() -> { if (episode == e) { artwork = b; updateSession(); updateNotification(); } });
            } catch (Throwable ignored) {
            }
        }, "artwork").start();
    }

    private static final java.util.regex.Pattern STAMP =
            java.util.regex.Pattern.compile("^\\W{0,3}((?:\\d{1,2}:)?\\d{1,2}:\\d{2})\\W{1,4}(.{2,90})$");

    /** Chapters written in the show notes as "12:34 Topic", when the audio file has none. */
    static List<Chapter> notesChapters(String html) {
        List<Chapter> out = new ArrayList<>();
        if (html == null || !html.contains(":")) return out;
        long last = -1;
        for (String line : FeedParser.plain(html).split("\n")) {
            java.util.regex.Matcher m = STAMP.matcher(line.trim());
            if (!m.matches()) continue;
            long t = 0;
            for (String p : m.group(1).split(":")) t = t * 60 + Long.parseLong(p);
            if (t * 1000 <= last) return new ArrayList<>();       // not in order: these aren't chapters
            last = t * 1000;
            out.add(new Chapter(last, m.group(2).trim()));
        }
        return out.size() < 3 ? new ArrayList<Chapter>() : out;
    }

    private long lastHeard, pausedAt;

    /** After a break it starts a little earlier, to pick up the thread: milliseconds, by how long ago it was. */
    private int stepBack(long since) {
        long gone = since <= 0 || !lib.stepBack() ? 0 : System.currentTimeMillis() - since;
        return gone > 24 * 3_600_000L ? 20_000 : gone > 3_600_000L ? 10_000 : gone > 5 * 60_000L ? 3_000 : 0;
    }

    void resume() {
        if (mp == null || !prepared) { keepGoing(); return; }
        if (!store.isAllowed(show.feedUrl)) { stopPlayback(); return; }
        if (blocked()) { start(show, episode); return; }         // says so
        applySpeed();
        wantPlay = true;
        if (mp.getPlaybackState() == Player.STATE_ENDED || finished) {     // replay from the start
            if (local && Downloads.local(this, episode.audioUrl) == null) { start(show, episode); return; }   // the download was tidied away
            mp.seekTo(0);
            outroDone = false;
        }
        else if (pausedAt > 0 && !preparing) { int back = stepBack(pausedAt); if (back > 0) mp.seekTo(Math.max(0, mp.getCurrentPosition() - back)); }
        pausedAt = 0;
        finished = false;
        mp.play();
        store.setPlayed(episode.audioUrl, false);
        handler.removeCallbacks(saver);
        handler.removeCallbacks(idle);
        handler.postDelayed(saver, 5000);
        startForeground(NOTIF_ID, buildNotification());
        notifyListeners();
    }

    void pause() {
        pausedAt = System.currentTimeMillis();
        wantPlay = false;
        waitingSince = 0;
        stayAwake(false);
        dontAwait();
        handler.removeCallbacks(retry);
        if (mp != null) mp.pause();      // also while loading or reconnecting, so the sleep timer always works
        savePosition();
        countListening();
        handler.removeCallbacks(saver);
        handler.removeCallbacks(idle);
        if (Build.VERSION.SDK_INT < 31) handler.postDelayed(idle, 10 * 60_000L);
        updateNotification();
        notifyListeners();
    }

    /** Paused for a while: from here on the notification may be swiped away. Later versions of Android allow that by themselves. */
    private final Runnable idle = () -> { if (!isPlaying() && !isPreparing()) stopForeground(false); };

    void toggle() {
        if (mp != null && prepared && mp.getPlayWhenReady() && mp.getPlaybackState() != Player.STATE_ENDED) {
            if (mp.getPlaybackSuppressionReason() != Player.PLAYBACK_SUPPRESSION_REASON_NONE) { mp.pause(); resume(); }   // silenced by another app
            else pause();
        } else if (prepared && finished && !lib.queue().isEmpty() && lib.autoPlayNext() && next()) { return; }      // done with this one: go on
        else if (prepared) resume();
        else if (preparing) { if (wantPlay) pause(); else { wantPlay = true; notifyListeners(); } }
        else if (waitingSince > 0) pause();
        else if (show != null && episode != null) start(show, episode);
    }

    /** Play, never pause: from a headset, a car or the notes. */
    void keepGoing() {
        if (prepared) {
            boolean going = mp.getPlayWhenReady() && mp.getPlaybackState() != Player.STATE_ENDED && mp.getPlaybackSuppressionReason() == Player.PLAYBACK_SUPPRESSION_REASON_NONE;
            if (!going) toggle();                              // while it fetches audio it counts as playing, so leave it be
        }
        else if (preparing || waitingSince > 0) { wantPlay = true; notifyListeners(); }
        else toggle();
    }

    void seekTo(int ms) {
        lastHeard = pausedAt = 0;                         // they chose the place themselves
        if (mp != null && prepared) {
            long d = mp.getDuration();
            if (d > 2000 && !mp.getPlayWhenReady()) ms = (int) Math.min(ms, d - 1000);      // while paused, reaching the end must not finish it and start the next one
            if (finished && local && Downloads.local(this, episode.audioUrl) == null) {      // the download was tidied away: stream it from there
                store.setPlayed(episode.audioUrl, false);
                store.setPosition(episode.audioUrl, Math.max(0, ms));
                start(show, episode);
                return;
            }
            mp.seekTo(Math.max(0, d > 0 ? Math.min(ms, d) : ms));
            if (finished && (d <= 0 || ms < d - 1000)) {        // went back into an episode that had ended
                finished = false;
                store.setPlayed(episode.audioUrl, false);
                if (mp.getPlayWhenReady()) { handler.removeCallbacks(saver); handler.postDelayed(saver, 5000); }
            }
            savePosition();
            notifyListeners();
        } else if (episode != null) {                          // still loading: it will start from there
            long d = episode.durationMs();
            store.setPosition(episode.audioUrl, (int) Math.max(0, d > 0 ? Math.min(ms, d - 1000) : ms));
            notifyListeners();
        }
    }

    void skipBack() { seekBy(-lib.skipBackSec() * 1000); }

    void skipForward() { seekBy(lib.skipFwdSec() * 1000); }

    /** Episode ended (or reached the outro): mark played, then play what's next in Up Next. */
    private void finishEpisode() {
        if (episode == null) return;
        Episode done = episode;
        if (!finished) lib.finishedOne();
        store.setPlayed(done.audioUrl, true);
        finished = true;                 // don't write a position back over "played"
        handler.removeCallbacks(saver);
        Downloads.played(this, done.audioUrl);
        lib.dequeue(done.audioUrl);
        Episode on = null;
        if (inOrder) for (Episode x : later) if (on == null && !store.played(x.audioUrl)) on = x;
        lib.setNextUp(done.feedUrl, on);
        countListening();
        if (sleepAtEnd) {
            sleepAtEnd = false;
            if (mp != null && prepared && mp.isPlaying()) mp.pause();
            updateNotification();
            notifyListeners();
            return;
        }
        List<Episode> q = new ArrayList<>();
        for (Episode e : lib.queue()) if (store.isAllowed(e.feedUrl)) q.add(e);
        Episode next = lib.autoPlayNext() ? upNext() : null, more = q.isEmpty() || lib.autoPlayNext() && next == null ? nextInShow() : null;
        if (next != null && !ready(next)) { Episode m = nextInShow(); if (m != null && ready(m)) next = m; }     // offline: a downloaded one from this show will do
        if (next == null) next = more;
        Show ns = next == null ? null : store.find(next.feedUrl);
        if (ns != null) {
            if (!q.isEmpty() && !q.get(0).audioUrl.equals(next.audioUrl) && !Downloads.online(this)) Ui.toast(this, "Offline: playing a downloaded episode");
            start(ns, next);
            byItself = true;
            return;
        }
        if (mp != null && prepared) { try { if (mp.isPlaying()) mp.pause(); } catch (Exception ignored) { } }
        updateNotification();
        notifyListeners();
    }

    /** Marked as played by hand while it is loaded: goes on to the next, or just stops here when it was paused. */
    void markPlayed() {
        if (episode == null) return;
        sleepAtEnd = false;
        if (isPlaying()) { finishEpisode(); return; }
        pause();
        finished = true;
        store.setPlayed(episode.audioUrl, true);
        lib.dequeue(episode.audioUrl);
        notifyListeners();
    }

    private boolean ready(Episode e) { return Downloads.canStream(this) || Downloads.local(this, e.audioUrl) != null; }

    /** Once a second: sleep timer and outro skipping. */
    private void tick() {
        if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) {
            sleepAt = 0;
            pause();
            if (mp != null) mp.setVolume(1f);
        } else if (sleepAt > 0 && mp != null) mp.setVolume(Math.min(1f, Math.max(0.05f, (sleepAt - System.currentTimeMillis()) / 20000f)));        // fades out over the last 20 seconds
        if (isPlaying() && show != null) {
            heardSeconds++;
            int outro = lib.outroSec(show.feedUrl) * 1000;
            int d = duration();
            if (outro > 0 && !outroDone && d > outro + 10000 && position() >= d - outro) { outroDone = true; finishEpisode(); }
        }
    }

    /** minutes > 0: pause after that long; -1: at the end of this episode; 0: off. */
    void setSleep(int minutes) {
        sleepAtEnd = minutes < 0;
        sleepAt = minutes > 0 ? System.currentTimeMillis() + minutes * 60000L : 0;
        if (mp != null) mp.setVolume(1f);
        notifyListeners();
    }

    void addSleep(int minutes) {
        if (sleepAt > 0) { sleepAt += minutes * 60000L; if (mp != null) mp.setVolume(1f); notifyListeners(); } else setSleep(minutes);
    }

    /** "", "End of episode", or minutes:seconds left. */
    String sleepLabel() {
        if (sleepAtEnd) return "End of episode";
        if (sleepAt <= 0) return "";
        return Ui.time(Math.max(0, sleepAt - System.currentTimeMillis()));
    }

    void setSpeed(float s) {
        speed = s;
        applySpeed();
        notifyListeners();
    }

    private void setupBoost() {
        try {
            if (enhancer != null) enhancer.release();
            if (mp == null || mp.getAudioSessionId() == C.AUDIO_SESSION_ID_UNSET) { enhancer = null; return; }
            enhancer = new android.media.audiofx.LoudnessEnhancer(mp.getAudioSessionId());
            enhancer.setTargetGain(900);    // +9 dB
            enhancer.setEnabled(boost());
        } catch (Throwable t) {
            enhancer = null;
        }
    }

    void setBoost(boolean on) {
        if (show != null) lib.setBoost(show.feedUrl, on);
        settle();
    }

    boolean boost() { return show == null ? lib.boost() : lib.boost(show.feedUrl); }

    /** Boost and trimming may have changed. */
    void settle() {
        if (enhancer != null) try { enhancer.setEnabled(boost()); } catch (Throwable ignored) { }
        if (mp != null) mp.setSkipSilenceEnabled(trimSilence());
        notifyListeners();
    }

    void seekBy(int deltaMs) {
        if (episode != null) seekTo((mp != null && prepared ? (int) mp.getCurrentPosition() : store.position(episode.audioUrl)) + deltaMs);
    }

    float cycleSpeed() {
        float to = Pickers.QUICK[0];
        for (int i = Pickers.QUICK.length - 1; i >= 0; i--) if (Pickers.QUICK[i] > speed + 0.01f) to = Pickers.QUICK[i];      // the next faster one, or round to the start
        speed = to;
        applySpeed();
        if (show != null) lib.setShowSpeed(show.feedUrl, speed);
        return speed;
    }

    private void applySpeed() {
        if (mp == null) return;
        mp.setPlaybackSpeed(speed);
    }

    /** Pocket Casts' "Trim silence": ExoPlayer skips quiet gaps. */
    void setTrimSilence(boolean on) {
        if (show != null) lib.setTrimSilence(show.feedUrl, on);
        settle();
    }

    boolean trimSilence() { return show == null ? lib.trimSilence() : lib.trimSilence(show.feedUrl); }

    private void readChapters(Metadata m) {
        boolean added = false;
        List<Chapter> fromNotes = readId3 ? new ArrayList<Chapter>() : new ArrayList<>(chapters);
        for (int i = 0; i < m.length(); i++) {
            Metadata.Entry en = m.get(i);
            if (!(en instanceof ChapterFrame)) continue;
            ChapterFrame cf = (ChapterFrame) en;
            String title = null;
            for (int j = 0; j < cf.getSubFrameCount(); j++) {
                Id3Frame f = cf.getSubFrame(j);
                if (f instanceof TextInformationFrame && "TIT2".equals(f.id)) {
                    TextInformationFrame t = (TextInformationFrame) f;
                    if (!t.values.isEmpty()) title = t.values.get(0);
                }
            }
            chapters.add(new Chapter(cf.startTimeMs, title != null ? title : "Chapter " + (chapters.size() + 1)));
            added = true;
        }
        if (added) {
            chapters.removeAll(fromNotes);
            java.util.Collections.sort(chapters, (x, y) -> Long.compare(x.startMs, y.startMs));
            readId3 = true;
            notifyListeners();
        }
    }

    List<Chapter> chapters() { return new ArrayList<>(chapters); }

    /** Index of the chapter playing now, or -1. */
    int currentChapter() {
        int pos = position(), idx = -1;
        for (int i = 0; i < chapters.size(); i++) if (chapters.get(i).startMs <= pos) idx = i;
        return idx;
    }

    /** Start of the next chapter, or of this one (or the one before, when it has only just begun). */
    boolean chapter(int by) {
        if (chapters.isEmpty()) return false;
        int c = currentChapter(), to = c + 1;
        if (by < 0) to = c >= 0 && position() - chapters.get(c).startMs > 3000 ? c : c - 1;
        if (to >= chapters.size()) return false;
        seekTo(to < 0 ? 0 : (int) chapters.get(to).startMs);
        return true;
    }

    float speed() { return speed; }

    boolean isPlaying() { return mp != null && prepared && mp.isPlaying(); }

    /** Loading at the start, or waiting for more audio. */
    boolean isPreparing() {
        return waitingSince > 0 || preparing && wantPlay || mp != null && prepared && mp.getPlayWhenReady() && mp.getPlaybackState() == Player.STATE_BUFFERING;
    }

    String error() { return error; }

    int position() { return mp != null && prepared ? (int) mp.getCurrentPosition() : 0; }

    boolean finished() { return finished; }

    int duration() {
        if (mp == null || !prepared) return 0;
        long d = mp.getDuration();
        return d == C.TIME_UNSET || d < 0 ? 0 : (int) d;
    }

    Show show() { return show; }

    Episode episode() { return episode; }

    private void savePosition() {
        if (mp != null && prepared && episode != null && !finished) store.setPosition(episode.audioUrl, (int) mp.getCurrentPosition());
    }

    /** Going on to something else. With only the goodbyes left, this one counts as played. */
    private void leave(String next) {
        savePosition();
        int d = duration();
        if (episode == null || finished || d <= 0 || position() <= 0 || d - position() >= Math.min(60_000, d * 3L / 100) || episode.audioUrl.equals(next)) return;
        store.setPlayed(episode.audioUrl, true);
        lib.finishedOne();
        lib.dequeue(episode.audioUrl);
        Downloads.played(this, episode.audioUrl);
        Episode on = null;
        if (inOrder) for (Episode x : later) if (on == null && !store.played(x.audioUrl)) on = x;
        lib.setNextUp(episode.feedUrl, on);
    }

    void stopPlayback() {
        leave(null);
        putBack();
        countListening();
        stayAwake(false);
        release();
        show = null;
        episode = null;
        stopForeground(true);
        notifyListeners();
        stopSelf();
    }

    private void release() {
        handler.removeCallbacks(saver);
        handler.removeCallbacks(retry);
        dontAwait();
        if (enhancer != null) { try { enhancer.release(); } catch (Throwable ignored) { } enhancer = null; }
        if (mp != null) {
            try { mp.release(); } catch (Exception ignored) { }
            mp = null;
            Downloads.settleSoon(this);
        }
        prepared = false;
        preparing = false;
    }

    private void updateSession() {
        if (session == null) return;
        int st = isPlaying() ? android.media.session.PlaybackState.STATE_PLAYING
                : isPreparing() ? android.media.session.PlaybackState.STATE_BUFFERING
                : episode != null ? android.media.session.PlaybackState.STATE_PAUSED
                : android.media.session.PlaybackState.STATE_STOPPED;
        session.setPlaybackState(new android.media.session.PlaybackState.Builder()
                .setActions(CAN)
                // Android 13+ draws these itself, so they carry the skip buttons that the notification shows on older phones
                .addCustomAction(new android.media.session.PlaybackState.CustomAction.Builder(ACTION_BACK, "Back " + lib.skipBackSec() + " seconds", R.drawable.ic_replay).build())
                .addCustomAction(new android.media.session.PlaybackState.CustomAction.Builder(ACTION_SKIP, "Ahead " + lib.skipFwdSec() + " seconds", R.drawable.ic_forward_media).build())
                .setState(st, position(), isPlaying() ? speed : 0f).build());
        if (episode != null) {
            session.setMetadata(new android.media.MediaMetadata.Builder()
                    .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, episode.title)
                    .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, show != null ? show.title : "")
                    .putBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
                    .putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, duration()).build());
        } else session.setMetadata(null);
    }

    private String onWidget = "";

    private void notifyListeners() {
        updateSession();
        String w = episode == null ? "" : episode.audioUrl + isPlaying();
        if (!w.equals(onWidget)) { onWidget = w; Widget.update(this); BrowseService.changed(); }
        if (!wantPlay || !isPlaying() && !isPreparing()) Awake.stopped(this);
        for (Listener l : new ArrayList<>(LISTENERS)) l.onStateChanged();
    }

    // ---- notification ----
    static void createChannel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            Class<?> ch = Class.forName("android.app.NotificationChannel");
            Object channel = ch.getConstructor(String.class, CharSequence.class, int.class)
                    .newInstance(CHANNEL, "Playback", 2 /* IMPORTANCE_LOW */);
            NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
            NotificationManager.class.getMethod("createNotificationChannel", ch).invoke(nm, channel);
        } catch (Exception ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    private Notification buildNotification() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                b = Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(this, CHANNEL);
            } catch (Exception e) {
                b = new Notification.Builder(this);
            }
        } else {
            b = new Notification.Builder(this);
        }
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), flags);
        PendingIntent toggle = PendingIntent.getService(this, 1,
                new Intent(this, PlayerService.class).setAction(ACTION_TOGGLE), flags);
        PendingIntent skip = PendingIntent.getService(this, 2,
                new Intent(this, PlayerService.class).setAction(ACTION_SKIP), flags);
        PendingIntent rewind = PendingIntent.getService(this, 4,
                new Intent(this, PlayerService.class).setAction(ACTION_BACK), flags);
        PendingIntent stop = PendingIntent.getService(this, 3,
                new Intent(this, PlayerService.class).setAction(ACTION_STOP), flags);
        boolean playing = isPlaying() || isPreparing();
        b.setSmallIcon(R.drawable.ic_podcasts)
                .setLargeIcon(artwork)
                .setColor(Ui.ACCENT)
                .setContentTitle(episode != null ? episode.title : "Ta Shma")
                .setContentText(error != null ? trouble() : waitingSince > 0 ? "Waiting for connection\u2026" : show != null ? show.title : "")
                .setContentIntent(open)
                .setDeleteIntent(stop)
                .setOngoing(playing)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(R.drawable.ic_replay, "Back " + lib.skipBackSec() + " seconds", rewind)
                .addAction(playing ? R.drawable.ic_pause_fill : R.drawable.ic_play_arrow_fill, playing ? "Pause" : "Play", toggle)
                .addAction(R.drawable.ic_forward_media, "Ahead " + lib.skipFwdSec() + " seconds", skip)
                .addAction(R.drawable.ic_close, "Stop", stop)
                .setStyle(new Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2)
                        .setMediaSession(session != null ? session.getSessionToken() : null));
        return b.build();
    }

    private void updateNotification() {
        if (show == null) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(NOTIF_ID, buildNotification());
    }

    @Override public void onDestroy() {
        boolean cut = wantPlay && isPlaying();          // nobody asked for this
        putBack();
        savePosition();
        countListening();
        stayAwake(false);
        handler.removeCallbacks(hook);
        release();
        handler.removeCallbacks(ticker);
        episode = null;
        updateSession();
        if (session != null) session.setActive(false);
        instance = null;
        notifyListeners();
        if (cut) Awake.playing(this);
        super.onDestroy();
    }
}
