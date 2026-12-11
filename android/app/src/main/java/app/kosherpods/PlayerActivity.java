package app.kosherpods;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;


/** Full-screen player for the current episode. */
public class PlayerActivity extends Activity implements PlayerService.Listener {
    private ImageView art;
    private TextView title, showName, elapsed, remaining, notes, err;
    private SeekBar seek;
    private Button playPause, speed;
    private boolean dragging;
    private final Handler handler = new Handler();
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            updateProgress();
            handler.postDelayed(this, 500);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("");
        getActionBar().setDisplayHomeAsUpEnabled(true);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = Ui.vertical(this, 20);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        scroll.addView(root);

        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.roundCorners(this, art, 24);
        if (!Ui.compact(this)) art.setElevation(Ui.dp(this, 10));
        int size = Ui.dp(this, Ui.compact(this) ? 170 : 260);
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        size = Math.min(size, Math.min(dm.widthPixels * 6 / 10, dm.heightPixels * 32 / 100)); // fit 480x640 at any density
        root.addView(art, new LinearLayout.LayoutParams(size, size));

        title = Ui.text(this, "", 22, Ui.TEXT, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 4));
        root.addView(title, Ui.matchWrap());
        showName = Ui.text(this, "", 15, Ui.ACCENT, true);
        showName.setGravity(Gravity.CENTER);
        root.addView(showName, Ui.matchWrap());

        err = Ui.text(this, "", 14, 0xFFB00020, false);
        err.setGravity(Gravity.CENTER);
        err.setVisibility(View.GONE);
        root.addView(err, Ui.matchWrap());

        seek = new SeekBar(this);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.TEXT));
        seek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.CARD_HI));
        LinearLayout.LayoutParams sl = Ui.matchWrap();
        sl.topMargin = Ui.dp(this, 16);
        root.addView(seek, sl);
        // big "board" of elapsed / remaining, in cards
        LinearLayout times = Ui.horizontal(this);
        LinearLayout c1 = Ui.card(this, true), c2 = Ui.card(this, true);
        c1.addView(Ui.label(this, "Elapsed"));
        c2.addView(Ui.label(this, "Remaining"));
        elapsed = Ui.text(this, "0:00", 26, Ui.TEXT, true);
        remaining = Ui.text(this, "--:--", 26, Ui.ACCENT, true);
        elapsed.setTypeface(android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD));
        remaining.setTypeface(android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD));
        c1.addView(elapsed);
        c2.addView(remaining);
        LinearLayout.LayoutParams w1 = Ui.weight(1), w2 = Ui.weight(1);
        w1.rightMargin = Ui.dp(this, 6);
        w2.leftMargin = Ui.dp(this, 6);
        times.addView(c1, w1);
        times.addView(c2, w2);
        LinearLayout.LayoutParams tlp = Ui.matchWrap();
        tlp.topMargin = Ui.dp(this, 8);
        root.addView(times, tlp);

        LinearLayout controls = Ui.horizontal(this);
        controls.setGravity(Gravity.CENTER);
        Library lib = new Library(this);
        Button back = Ui.button(this, "↺ " + lib.skipBackSec());
        playPause = Ui.primary(this, "Play");
        playPause.setMinWidth(Ui.dp(this, 120));
        playPause.setMinHeight(Ui.dp(this, 56));
        playPause.setTextSize(18);
        playPause.setBackground(Ui.round(this, Ui.ACCENT, 28));
        Button fwd = Ui.button(this, lib.skipFwdSec() + " ↻");
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cp.leftMargin = cp.rightMargin = Ui.dp(this, 8);
        controls.addView(back, cp);
        controls.addView(playPause, cp);
        controls.addView(fwd, cp);
        LinearLayout.LayoutParams clp = Ui.matchWrap();
        clp.topMargin = Ui.dp(this, 12);
        root.addView(controls, clp);

        LinearLayout row2 = Ui.horizontal(this);
        row2.setGravity(Gravity.CENTER);
        speed = Ui.button(this, "1.0×");
        Button stop = Ui.button(this, "Stop");
        sleepBtn = Ui.button(this, "Sleep");
        boostBtn = Ui.button(this, "Boost");
        Button upNext = Ui.button(this, "Up Next");
        LinearLayout.LayoutParams cp2 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cp2.leftMargin = cp2.rightMargin = Ui.dp(this, 4);
        cp2.topMargin = Ui.dp(this, 8);
        row2.addView(speed, cp2);
        row2.addView(sleepBtn, cp2);
        row2.addView(boostBtn, cp2);
        root.addView(row2, Ui.matchWrap());
        LinearLayout row3 = Ui.horizontal(this);
        row3.setGravity(Gravity.CENTER);
        trimBtn = Ui.button(this, "Trim");
        chapBtn = Ui.button(this, "Chapters");
        chapBtn.setVisibility(View.GONE);
        row3.addView(trimBtn, cp2);
        row3.addView(chapBtn, cp2);
        row3.addView(upNext, cp2);
        row3.addView(stop, cp2);
        trimBtn.setOnClickListener(v -> toggleTrim());
        chapBtn.setOnClickListener(v -> pickChapter());
        root.addView(row3, Ui.matchWrap());
        sleepBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickSleep(); }
        });
        boostBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { PlayerService s = PlayerService.get(); if (s != null) s.setBoost(!s.boost()); }
        });
        upNext.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new android.content.Intent(PlayerActivity.this, QueueActivity.class)); }
        });

        notes = Ui.text(this, "", 14, Ui.SUBTLE, false);
        notes.setLinkTextColor(Ui.ACCENT);
        notes.setPadding(0, Ui.dp(this, 20), 0, 0);
        notes.setMovementMethod(LinkMovementMethod.getInstance());
        root.addView(notes, Ui.matchWrap());

        setContentView(scroll);
        if (Ui.compact(this)) { title.setMaxLines(2); title.setEllipsize(android.text.TextUtils.TruncateAt.END); }
        TextView keys = Ui.text(this, "5 play/pause \u00b7 4/6 skip \u00b7 1/3 \u00b12 min\n2 speed \u00b7 7 sleep \u00b7 8 boost \u00b7 9 Up Next\n* trim silence \u00b7 # chapters", 12, Ui.SUBTLE, false);
        keys.setGravity(Gravity.CENTER);
        keys.setPadding(0, Ui.dp(this, 10), 0, 0);
        if (Ui.keypad(this)) ((LinearLayout) scroll.getChildAt(0)).addView(keys, ((LinearLayout) scroll.getChildAt(0)).indexOfChild(notes));
        playPause.requestFocus();

        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { PlayerService s = PlayerService.get(); if (s != null) s.skipBack(); }
        });
        fwd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { PlayerService s = PlayerService.get(); if (s != null) s.skipForward(); }
        });
        playPause.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { PlayerService s = PlayerService.get(); if (s != null) s.toggle(); }
        });
        speed.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickSpeed(); }
        });
        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                PlayerService s = PlayerService.get();
                if (s != null) s.stopPlayback();
                finish();
            }
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser) elapsed.setText(Ui.time(p));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                dragging = false;
                PlayerService s = PlayerService.get();
                if (s != null) s.seekTo(sb.getProgress());
            }
        });
    }

    private String shownEpisode;
    private Button sleepBtn, boostBtn, trimBtn, chapBtn;

    private void toggleTrim() {
        PlayerService s = PlayerService.get();
        if (s == null) return;
        s.setTrimSilence(!s.trimSilence());
        Ui.toast(this, s.trimSilence() ? "Trim silence on" : "Trim silence off");
    }

    private void pickChapter() {
        PlayerService s = PlayerService.get();
        if (s == null) return;
        final java.util.List<PlayerService.Chapter> ch = s.chapters();
        if (ch.isEmpty()) { Ui.toast(this, "No chapters in this episode"); return; }
        String[] items = new String[ch.size()];
        for (int i = 0; i < items.length; i++) items[i] = Ui.time(ch.get(i).startMs) + "  " + ch.get(i).title;
        new android.app.AlertDialog.Builder(this).setTitle("Chapters")
                .setSingleChoiceItems(items, s.currentChapter(), (d, w) -> {
                    d.dismiss();
                    PlayerService p = PlayerService.get();
                    if (p != null) p.seekTo((int) ch.get(w).startMs);
                }).setNegativeButton("Cancel", null).show();
    }

    private void pickSpeed() {
        final PlayerService s = PlayerService.get();
        if (s == null) return;
        Pickers.speed(this, "Playback speed", s.speed(), null, new Pickers.FloatPick() {
            @Override public void pick(float v) {
                s.setSpeed(v);
                // remember for this show
                if (s.show() != null) new Library(PlayerActivity.this).setShowSpeed(s.show().feedUrl, v);
            }
        });
    }

    private void pickSleep() {
        final PlayerService s = PlayerService.get();
        if (s == null) return;
        Pickers.sleep(this, new Pickers.IntPick() {
            @Override public void pick(int m) { s.setSleep(m); }
        });
    }

    @Override public void onStateChanged() {
        PlayerService s = PlayerService.get();
        if (s == null || s.episode() == null) {
            // the service may still be starting up right after tapping an episode
            if (PlayerService.pendingEpisode != null) {
                title.setText(PlayerService.pendingEpisode.title);
                playPause.setText("…");
                return;
            }
            title.setText("Nothing playing");
            showName.setText("");
            playPause.setText("Play");
            return;
        }
        Episode e = s.episode();
        if (!e.audioUrl.equals(shownEpisode)) {
            shownEpisode = e.audioUrl;
            title.setText(e.title);
            showName.setText(s.show().title);
            notes.setText(FeedParser.plain(e.description));
            ImageLoader.load(this, !e.imageUrl.isEmpty() ? e.imageUrl : s.show().imageUrl, art, Ui.dp(this, 220));
        }
        playPause.setText(s.isPreparing() ? "Loading…" : s.isPlaying() ? "Pause" : "Play");
        speed.setText(Pickers.speed(s.speed()));
        String sl = s.sleepLabel();
        sleepBtn.setText(sl.isEmpty() ? "Sleep" : "☾ " + sl);
        sleepBtn.setTextColor(sl.isEmpty() ? Ui.TEXT : Ui.ACCENT);
        boostBtn.setText(s.boost() ? "Boost ✓" : "Boost");
        boostBtn.setTextColor(s.boost() ? Ui.ACCENT : Ui.TEXT);
        trimBtn.setText(s.trimSilence() ? "Trim ✓" : "Trim");
        trimBtn.setTextColor(s.trimSilence() ? Ui.ACCENT : Ui.TEXT);
        chapBtn.setVisibility(s.chapters().isEmpty() ? View.GONE : View.VISIBLE);
        if (s.error() != null) { err.setText(s.error()); err.setVisibility(View.VISIBLE); }
        else err.setVisibility(View.GONE);
        updateProgress();
    }

    private void updateProgress() {
        PlayerService s = PlayerService.get();
        if (s == null || dragging) return;
        String sl = s.sleepLabel();
        if (sleepBtn != null && !sl.isEmpty()) sleepBtn.setText("☾ " + sl);
        int d = s.duration(), p = s.position();
        seek.setMax(Math.max(d, 1));
        seek.setProgress(p);
        elapsed.setText(Ui.time(p));
        remaining.setText(d > 0 ? Ui.time(d - p) : "--:--");
    }

    @Override protected void onResume() {
        super.onResume();
        PlayerService.addListener(this);
        onStateChanged();
        handler.post(ticker);
        // re-check shortly in case the service was just being created
        handler.postDelayed(new Runnable() { @Override public void run() { onStateChanged(); } }, 300);
    }

    @Override protected void onPause() {
        PlayerService.removeListener(this);
        handler.removeCallbacks(ticker);
        super.onPause();
    }

    @Override public boolean onNavigateUp() { finish(); return true; }

    /** Keypad shortcuts: 5 / OK play-pause, 4 back 15s, 6 ahead 30s, 1 / 3 back / ahead 2 min, 0 speed. */
    @Override public boolean onKeyDown(int code, android.view.KeyEvent e) {
        PlayerService s = PlayerService.get();
        if (s != null) {
            switch (code) {
                case android.view.KeyEvent.KEYCODE_5:
                case android.view.KeyEvent.KEYCODE_SPACE:
                    s.toggle(); return true;
                case android.view.KeyEvent.KEYCODE_4: s.skipBack(); return true;
                case android.view.KeyEvent.KEYCODE_6: s.skipForward(); return true;
                case android.view.KeyEvent.KEYCODE_2: pickSpeed(); return true;
                case android.view.KeyEvent.KEYCODE_7: pickSleep(); return true;
                case android.view.KeyEvent.KEYCODE_8: s.setBoost(!s.boost()); Ui.toast(this, s.boost() ? "Volume boost on" : "Volume boost off"); return true;
                case android.view.KeyEvent.KEYCODE_9: startActivity(new android.content.Intent(this, QueueActivity.class)); return true;
                case android.view.KeyEvent.KEYCODE_1: s.seekBy(-120000); return true;
                case android.view.KeyEvent.KEYCODE_3: s.seekBy(120000); return true;
                case android.view.KeyEvent.KEYCODE_0: s.cycleSpeed(); onStateChanged(); return true;
                case android.view.KeyEvent.KEYCODE_STAR: toggleTrim(); return true;
                case android.view.KeyEvent.KEYCODE_POUND: pickChapter(); return true;
                default: break;
            }
        }
        return super.onKeyDown(code, e);
    }
}
