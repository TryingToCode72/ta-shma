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
    private String error;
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
    private android.media.session.MediaSession session;


    private final Runnable saver = new Runnable() {
        @Override public void run() {
            savePosition();
            if (heardSeconds > 0) { lib.addListening(heardSeconds); heardSeconds = 0; }
            handler.postDelayed(this, 5000);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        store = new Store(this);
        lib = new Library(this);
        handler.post(ticker);
        createChannel(this);
        // hardware media keys (keypad, wired/Bluetooth headset buttons)
        session = new android.media.session.MediaSession(this, "TaShma");
        session.setCallback(new android.media.session.MediaSession.Callback() {
            @Override public void onPlay() { if (prepared) resume(); else toggle(); }
            @Override public void onPause() { pause(); }
            @Override public void onStop() { stopPlayback(); }
            @Override public void onFastForward() { skipForward(); }
            @Override public void onRewind() { skipBack(); }
            @Override public void onSeekTo(long pos) { seekTo((int) pos); }
            @Override public void onSkipToNext() { skipForward(); }
            @Override public void onSkipToPrevious() { skipBack(); }
        });
        session.setFlags(android.media.session.MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                | android.media.session.MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setActive(true);
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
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

    private void start(Show s, Episode e) {
        if (!store.isAllowed(s.feedUrl)) { stopPlayback(); return; }
        savePosition();
        release();
        show = s;
        episode = e;
        prepared = false;
        preparing = true;
        finished = false;
        error = null;
        speed = lib.speedFor(s.feedUrl);
        lib.addHistory(e);
        lib.dequeue(e.audioUrl);
        loadArtwork(e);
        startForeground(NOTIF_ID, buildNotification());
        chapters.clear();
        readId3 = false;
        chapters.addAll(notesChapters(e.description));
        mp = new ExoPlayer.Builder(this)
                .setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .setSeekBackIncrementMs(lib.skipBackSec() * 1000L)
                .setSeekForwardIncrementMs(lib.skipFwdSec() * 1000L)
                .build();
        mp.setSkipSilenceEnabled(lib.trimSilence());
        mp.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY && !prepared) {
                    prepared = true;
                    preparing = false;
                    long d = mp.getDuration();
                    int pos = store.position(episode.audioUrl);
                    int intro = lib.introSec(show.feedUrl) * 1000;
                    int outro = lib.outroSec(show.feedUrl) * 1000;
                    if (pos > 0 && (d <= 0 || pos < d - 5000 - outro)) mp.seekTo(pos);
                    else if (intro > 0 && (d <= 0 || intro < d)) mp.seekTo(intro);
                    setupBoost();
                    resume();
                } else if (state == Player.STATE_ENDED) {
                    finishEpisode();
                } else {
                    notifyListeners();
                }
            }
            @Override public void onIsPlayingChanged(boolean playing) {
                updateNotification();
                notifyListeners();
            }
            @Override public void onAudioSessionIdChanged(int id) { setupBoost(); }
            @Override public void onPlayerError(PlaybackException ex) {
                error = "Could not play this episode (" + ex.getErrorCodeName() + ")";
                preparing = false;
                prepared = false;
                handler.removeCallbacks(saver);
                updateNotification();
                notifyListeners();
            }
            @Override public void onMetadata(Metadata m) { readChapters(m); }
        });
        try {
            java.io.File local = Downloads.local(this, e.audioUrl);
            android.net.Uri uri = local != null ? android.net.Uri.fromFile(local) : android.net.Uri.parse(e.audioUrl);
            mp.setMediaItem(MediaItem.fromUri(uri));
            mp.prepare();
        } catch (Exception ex) {
            error = "Could not open this episode: " + ex.getMessage();
            preparing = false;
        }
        notifyListeners();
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

    void resume() {
        if (mp == null || !prepared) return;
        applySpeed();
        if (mp.getPlaybackState() == Player.STATE_ENDED) mp.seekTo(0);     // replay from the start
        finished = false;
        mp.play();
        store.setPlayed(episode.audioUrl, false);
        handler.removeCallbacks(saver);
        handler.postDelayed(saver, 5000);
        startForeground(NOTIF_ID, buildNotification());
        notifyListeners();
    }

    void pause() {
        if (mp != null && prepared) {
            mp.pause();                  // also while buffering, so the sleep timer always works
            savePosition();
        }
        handler.removeCallbacks(saver);
        updateNotification();
        notifyListeners();
    }

    void toggle() {
        if (mp != null && prepared && mp.getPlayWhenReady() && mp.getPlaybackState() != Player.STATE_ENDED) pause();
        else if (prepared) resume();
        else if (show != null && episode != null && !preparing) start(show, episode);
    }

    void seekTo(int ms) {
        if (mp != null && prepared) {
            long d = mp.getDuration();
            mp.seekTo(Math.max(0, d > 0 ? Math.min(ms, d) : ms));
            savePosition();
            notifyListeners();
        }
    }

    void skipBack() { seekBy(-lib.skipBackSec() * 1000); }

    void skipForward() { seekBy(lib.skipFwdSec() * 1000); }

    /** Episode ended (or reached the outro): mark played, then play what's next in Up Next. */
    private void finishEpisode() {
        if (episode == null) return;
        Episode done = episode;
        store.setPlayed(done.audioUrl, true);
        finished = true;                 // don't write a position back over "played"
        handler.removeCallbacks(saver);
        if (lib.deleteWhenPlayed() && Downloads.state(this, done.audioUrl) == Downloads.DONE) Downloads.delete(this, done.audioUrl);
        Episode next = lib.popNext(done.audioUrl);
        while (next != null && !store.isAllowed(next.feedUrl)) next = lib.popNext(next.audioUrl);
        if (sleepAtEnd) {
            sleepAtEnd = false;
            if (next != null) lib.enqueue(next, true);
            if (mp != null && prepared && mp.isPlaying()) mp.pause();
            updateNotification();
            notifyListeners();
            return;
        }
        if (next != null && lib.autoPlayNext() && store.isAllowed(next.feedUrl)) {
            Show ns = store.find(next.feedUrl);
            start(ns != null ? ns : next.show(), next);
            return;
        }
        if (next != null) lib.enqueue(next, true);
        if (mp != null && prepared) { try { if (mp.isPlaying()) mp.pause(); } catch (Exception ignored) { } }
        updateNotification();
        notifyListeners();
    }

    /** Once a second: sleep timer and outro skipping. */
    private void tick() {
        if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) {
            sleepAt = 0;
            pause();
        }
        if (isPlaying() && show != null) {
            heardSeconds++;
            int outro = lib.outroSec(show.feedUrl) * 1000;
            int d = duration();
            if (outro > 0 && d > outro + 10000 && position() >= d - outro) finishEpisode();
        }
    }

    /** minutes > 0: pause after that long; -1: at the end of this episode; 0: off. */
    void setSleep(int minutes) {
        sleepAtEnd = minutes < 0;
        sleepAt = minutes > 0 ? System.currentTimeMillis() + minutes * 60000L : 0;
        notifyListeners();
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
            enhancer.setEnabled(lib.boost());
        } catch (Throwable t) {
            enhancer = null;
        }
    }

    void setBoost(boolean on) {
        lib.setBoost(on);
        if (enhancer != null) try { enhancer.setEnabled(on); } catch (Throwable ignored) { }
        notifyListeners();
    }

    boolean boost() { return lib.boost(); }

    void seekBy(int deltaMs) {
        if (mp != null && prepared) seekTo((int) mp.getCurrentPosition() + deltaMs);
    }

    float cycleSpeed() {
        float[] speeds = {1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 0.8f};
        int idx = 0;
        for (int i = 0; i < speeds.length; i++) if (Math.abs(speeds[i] - speed) < 0.01f) idx = i;
        speed = speeds[(idx + 1) % speeds.length];
        applySpeed();
        return speed;
    }

    private void applySpeed() {
        if (mp == null) return;
        mp.setPlaybackSpeed(speed);
    }

    /** Pocket Casts' "Trim silence": ExoPlayer skips quiet gaps. */
    void setTrimSilence(boolean on) {
        lib.setTrimSilence(on);
        if (mp != null) mp.setSkipSilenceEnabled(on);
        notifyListeners();
    }

    boolean trimSilence() { return lib.trimSilence(); }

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

    float speed() { return speed; }

    boolean isPlaying() { return mp != null && prepared && mp.isPlaying(); }

    /** Loading at the start, or waiting for more audio. */
    boolean isPreparing() {
        return preparing || mp != null && prepared && mp.getPlayWhenReady() && mp.getPlaybackState() == Player.STATE_BUFFERING;
    }

    String error() { return error; }

    int position() { return mp != null && prepared ? (int) mp.getCurrentPosition() : 0; }

    int duration() {
        if (mp == null || !prepared) return 0;
        long d = mp.getDuration();
        return d == C.TIME_UNSET || d < 0 ? 0 : (int) d;
    }

    Show show() { return show; }

    Episode episode() { return episode; }

    private void savePosition() {
        if (mp != null && prepared && episode != null && !finished) {
            store.setPosition(episode.audioUrl, (int) mp.getCurrentPosition());
        }
    }

    void stopPlayback() {
        savePosition();
        release();
        show = null;
        episode = null;
        stopForeground(true);
        notifyListeners();
        stopSelf();
    }

    private void release() {
        handler.removeCallbacks(saver);
        if (enhancer != null) { try { enhancer.release(); } catch (Throwable ignored) { } enhancer = null; }
        if (mp != null) {
            try { mp.release(); } catch (Exception ignored) { }
            mp = null;
        }
        prepared = false;
        preparing = false;
    }

    private void updateSession() {
        if (session == null) return;
        long actions = android.media.session.PlaybackState.ACTION_PLAY | android.media.session.PlaybackState.ACTION_PAUSE
                | android.media.session.PlaybackState.ACTION_PLAY_PAUSE | android.media.session.PlaybackState.ACTION_STOP
                | android.media.session.PlaybackState.ACTION_SEEK_TO | android.media.session.PlaybackState.ACTION_FAST_FORWARD | android.media.session.PlaybackState.ACTION_REWIND
                | android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT | android.media.session.PlaybackState.ACTION_SKIP_TO_PREVIOUS;
        int st = isPlaying() ? android.media.session.PlaybackState.STATE_PLAYING
                : preparing ? android.media.session.PlaybackState.STATE_BUFFERING
                : episode != null ? android.media.session.PlaybackState.STATE_PAUSED
                : android.media.session.PlaybackState.STATE_STOPPED;
        session.setPlaybackState(new android.media.session.PlaybackState.Builder()
                .setActions(actions).setState(st, position(), isPlaying() ? speed : 0f).build());
        if (episode != null) {
            session.setMetadata(new android.media.MediaMetadata.Builder()
                    .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, episode.title)
                    .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, show != null ? show.title : "")
                    .putBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
                    .putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, duration()).build());
        }
    }

    private void notifyListeners() {
        updateSession();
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
        boolean playing = isPlaying();
        b.setSmallIcon(R.drawable.ic_podcasts)
                .setLargeIcon(artwork)
                .setColor(Ui.ACCENT)
                .setContentTitle(episode != null ? episode.title : "Ta Shma")
                .setContentText(error != null ? "Couldn't play this episode" : show != null ? show.title : "")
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
        savePosition();
        release();
        handler.removeCallbacks(ticker);
        if (session != null) { session.setActive(false); session.release(); session = null; }
        instance = null;
        notifyListeners();
        super.onDestroy();
    }
}
