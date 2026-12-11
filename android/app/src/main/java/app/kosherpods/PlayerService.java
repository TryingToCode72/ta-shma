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
import android.media.MediaPlayer;
import android.media.PlaybackParams;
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
public class PlayerService extends Service implements AudioManager.OnAudioFocusChangeListener {
    static final String ACTION_PLAY = "app.kosherpods.PLAY";
    static final String ACTION_TOGGLE = "app.kosherpods.TOGGLE";
    static final String ACTION_STOP = "app.kosherpods.STOP";
    static final String ACTION_SKIP = "app.kosherpods.SKIP";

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

    private MediaPlayer mp;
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
    private AudioManager audio;
    private boolean pausedForFocus;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private android.media.session.MediaSession session;

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pause(); }
    };

    private final Runnable saver = new Runnable() {
        @Override public void run() {
            savePosition();
            handler.postDelayed(this, 5000);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        store = new Store(this);
        lib = new Library(this);
        handler.post(ticker);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        createChannel(this);
        // hardware media keys (keypad, wired/Bluetooth headset buttons)
        session = new android.media.session.MediaSession(this, "TaShma");
        session.setCallback(new android.media.session.MediaSession.Callback() {
            @Override public void onPlay() { if (prepared) resume(); else toggle(); }
            @Override public void onPause() { pause(); }
            @Override public void onStop() { stopPlayback(); }
            @Override public void onFastForward() { skipForward(); }
            @Override public void onRewind() { skipBack(); }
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
        error = null;
        speed = lib.speedFor(s.feedUrl);
        startForeground(NOTIF_ID, buildNotification());
        mp = new MediaPlayer();
        mp.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
        mp.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
        mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            @Override public void onPrepared(MediaPlayer m) {
                prepared = true;
                preparing = false;
                int pos = store.position(episode.audioUrl);
                int intro = lib.introSec(show.feedUrl) * 1000;
                if (pos > 0 && pos < m.getDuration() - 5000) m.seekTo(pos);
                else if (intro > 0 && intro < m.getDuration()) m.seekTo(intro);
                setupBoost();
                resume();
            }
        });
        mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override public void onCompletion(MediaPlayer m) { finishEpisode(); }
        });
        mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override public boolean onError(MediaPlayer m, int what, int extra) {
                error = "Could not play this episode (" + what + "/" + extra + ")";
                preparing = false;
                prepared = false;
                handler.removeCallbacks(saver);
                updateNotification();
                notifyListeners();
                return true;
            }
        });
        try {
            java.io.File local = Downloads.local(this, e.audioUrl);
            if (local != null) mp.setDataSource(local.getAbsolutePath());
            else mp.setDataSource(e.audioUrl);
            mp.prepareAsync();
        } catch (Exception ex) {
            error = "Could not open this episode: " + ex.getMessage();
            preparing = false;
        }
        notifyListeners();
    }

    @SuppressWarnings("deprecation")
    void resume() {
        if (mp == null || !prepared) return;
        int r = audio.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        if (r != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        applySpeed();
        mp.start();
        store.setPlayed(episode.audioUrl, false);
        handler.removeCallbacks(saver);
        handler.postDelayed(saver, 5000);
        startForeground(NOTIF_ID, buildNotification());
        notifyListeners();
    }

    void pause() {
        if (mp != null && prepared && mp.isPlaying()) {
            mp.pause();
            savePosition();
        }
        handler.removeCallbacks(saver);
        updateNotification();
        notifyListeners();
    }

    void toggle() {
        if (isPlaying()) pause();
        else if (prepared) resume();
        else if (show != null && episode != null && !preparing) start(show, episode);
    }

    void seekTo(int ms) {
        if (mp != null && prepared) {
            mp.seekTo(Math.max(0, Math.min(ms, mp.getDuration())));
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
        handler.removeCallbacks(saver);
        if (lib.deleteWhenPlayed() && Downloads.state(this, done.audioUrl) == Downloads.DONE) Downloads.delete(this, done.audioUrl);
        Episode next = lib.popNext(done.audioUrl);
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
        if (mp != null && prepared) seekTo(mp.getCurrentPosition() + deltaMs);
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
        if (mp == null || !prepared) return;
        boolean wasPlaying = mp.isPlaying();
        try {
            PlaybackParams p = mp.getPlaybackParams();
            p.setSpeed(speed);
            mp.setPlaybackParams(p);
            if (!wasPlaying) mp.pause(); // setPlaybackParams starts playback on some devices
        } catch (Exception ignored) {
        }
    }

    float speed() { return speed; }

    boolean isPlaying() {
        try {
            return mp != null && prepared && mp.isPlaying();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    boolean isPreparing() { return preparing; }

    String error() { return error; }

    int position() { return mp != null && prepared ? mp.getCurrentPosition() : 0; }

    int duration() { return mp != null && prepared ? mp.getDuration() : 0; }

    Show show() { return show; }

    Episode episode() { return episode; }

    private void savePosition() {
        if (mp != null && prepared && episode != null) {
            try {
                store.setPosition(episode.audioUrl, mp.getCurrentPosition());
            } catch (IllegalStateException ignored) {
            }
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

    @Override public void onAudioFocusChange(int change) {
        if (change == AudioManager.AUDIOFOCUS_LOSS) {
            pause();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if (isPlaying()) { pausedForFocus = true; pause(); }
        } else if (change == AudioManager.AUDIOFOCUS_GAIN && pausedForFocus) {
            pausedForFocus = false;
            resume();
        }
    }

    private void updateSession() {
        if (session == null) return;
        long actions = android.media.session.PlaybackState.ACTION_PLAY | android.media.session.PlaybackState.ACTION_PAUSE
                | android.media.session.PlaybackState.ACTION_PLAY_PAUSE | android.media.session.PlaybackState.ACTION_STOP
                | android.media.session.PlaybackState.ACTION_FAST_FORWARD | android.media.session.PlaybackState.ACTION_REWIND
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
        PendingIntent stop = PendingIntent.getService(this, 3,
                new Intent(this, PlayerService.class).setAction(ACTION_STOP), flags);
        boolean playing = isPlaying();
        b.setSmallIcon(playing ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause)
                .setContentTitle(episode != null ? episode.title : "Ta Shma")
                .setContentText(error != null ? error : show != null ? show.title : "")
                .setContentIntent(open)
                .setDeleteIntent(stop)
                .setOngoing(playing)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        playing ? "Pause" : "Play", toggle)
                .addAction(android.R.drawable.ic_media_ff, "+" + lib.skipFwdSec() + "s", skip)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stop)
                .setStyle(new Notification.MediaStyle().setShowActionsInCompactView(0, 1)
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
        try { unregisterReceiver(noisy); } catch (Exception ignored) { }
        audio.abandonAudioFocus(this);
        handler.removeCallbacks(ticker);
        if (session != null) { session.setActive(false); session.release(); session = null; }
        instance = null;
        notifyListeners();
        super.onDestroy();
    }
}
