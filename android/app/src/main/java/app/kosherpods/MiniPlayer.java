package app.kosherpods;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * Bar above the tabs: artwork, title, play/pause and progress, coloured from the artwork.
 * After a restart it offers the last episode, paused where it stopped.
 */
final class MiniPlayer implements PlayerService.Listener {
    final LinearLayout view;
    private final Activity a;
    private final LinearLayout card;
    private final TextView title, sub;
    private final ImageView art, toggle, back;
    private final Ui.Bar bar;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() { progress(); handler.postDelayed(this, 1000); }
    };

    MiniPlayer(final Activity a) {
        this.a = a;
        boolean small = Ui.compact(a);
        view = Ui.vertical(a);
        view.setPadding(Ui.dp(a, 8), Ui.dp(a, 2), Ui.dp(a, 8), Ui.dp(a, small ? 2 : 4));
        card = Ui.vertical(a);
        Ui.tap(card, 10, v -> {
            PlayerService s = PlayerService.get();
            if (s != null && s.error() != null) Rows.toggle(a); else open();
        });
        card.setOnTouchListener(new View.OnTouchListener() {                 // a swipe up opens the player too
            private float x, y;
            @Override public boolean onTouch(View v, android.view.MotionEvent e) {
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { x = e.getRawX(); y = e.getRawY(); }
                else if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP && y - e.getRawY() > Ui.dp(a, 24)) { v.setPressed(false); open(); return true; }
                else if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP && Math.abs(e.getRawX() - x) > Ui.dp(a, 48)) {         // sideways: skip
                    PlayerService s = PlayerService.get();
                    v.setPressed(false);
                    if (s != null && s.episode() != null) {
                        boolean on = e.getRawX() > x;
                        if (on) s.skipForward(); else s.skipBack();
                        Library l = new Library(a);
                        Ui.toast(a, on ? "Ahead " + l.skipFwdSec() + " seconds" : "Back " + l.skipBackSec() + " seconds");
                    }
                    return true;
                }
                return false;
            }
        });
        Ui.asButton(card);
        LinearLayout row = Ui.horizontal(a);
        row.setPadding(Ui.dp(a, 8), 0, small ? 0 : Ui.dp(a, 4), 0);
        row.setMinimumHeight(Ui.touch(a, 44));
        int air = small ? 5 : 8;
        art = Ui.art(a, small ? 34 : 42, 6);
        row.addView(art, Ui.margins(a, (LinearLayout.LayoutParams) art.getLayoutParams(), 0, air, 0, air));
        LinearLayout t = Ui.vertical(a);
        title = Ui.lines(Ui.text(a, "", 14, Ui.TEXT, Ui.BOLD), 1);
        sub = Ui.lines(Ui.text(a, "", 12, 0xFFD5D9E2, Ui.REGULAR), 1);
        Ui.cap(title, 1.3f);
        if (android.provider.Settings.Global.getFloat(a.getContentResolver(), "animator_duration_scale", 1f) > 0) {        // a long title runs past once
            title.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
            title.setMarqueeRepeatLimit(1);
            title.setHorizontalFadingEdgeEnabled(true);
            title.setFadingEdgeLength(Ui.dp(a, 14));
        }
        Ui.cap(sub, 1.3f);
        t.addView(title);
        t.addView(sub, Ui.margins(a, Ui.matchWrap(), 0, 2, 0, 0));
        row.addView(t, Ui.margins(a, Ui.weight(1), 10, air, 4, air));
        float box = small ? 38 : 48;
        back = Ui.iconButton(a, R.drawable.ic_replay, "Skip back", box, 24, Ui.TEXT, v -> { PlayerService s = PlayerService.get(); if (s != null) s.skipBack(); });
        if (!small) {                                                        // with its seconds inside, as in the full player
            FrameLayout f = new FrameLayout(a);
            f.addView(back);
            TextView n = Ui.text(a, String.valueOf(new Library(a).skipBackSec()), 7, Ui.TEXT, Ui.BOLD);
            n.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(a, 7.5f));
            n.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.CENTER);
            nl.topMargin = Ui.dp(a, 2);
            f.addView(n, nl);
            row.addView(f, new LinearLayout.LayoutParams(-2, -2));
        }
        toggle = Ui.iconButton(a, R.drawable.ic_play_arrow_fill, "Play", box, 28, Ui.TEXT, v -> toggle());
        if (small) {                                                         // as tall as the bar, so it is easy to hit
            int side = (Math.max(Ui.dp(a, 54), Ui.touch(a, 48)) - Ui.dp(a, 28)) / 2;
            toggle.setPadding(side, 0, side, 0);
            row.addView(toggle, new LinearLayout.LayoutParams(Math.max(Ui.dp(a, 54), Ui.touch(a, 48)), ViewGroup.LayoutParams.MATCH_PARENT));
        } else row.addView(toggle);
        card.addView(row, Ui.matchWrap());
        bar = new Ui.Bar(a);
        bar.fill = Ui.TEXT;
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(2, Ui.dp(a, 2)));
        bl.leftMargin = bl.rightMargin = Ui.dp(a, 8);
        card.addView(bar, bl);
        view.addView(card, Ui.matchWrap());
        onStateChanged();
    }

    /** What's loaded, or else the last episode listened to, unless it's finished or no longer allowed. */
    private Episode episode() {
        PlayerService s = PlayerService.get();
        if (s != null && s.episode() != null) return s.episode();
        if (PlayerService.pendingEpisode != null) return PlayerService.pendingEpisode;
        return last(a);
    }

    static Episode last(Activity a) {
        Store store = new Store(a);
        Library lib = new Library(a);
        List<Episode> h = lib.history();
        Episode e = h.isEmpty() ? null : h.get(0);
        if (e != null && !store.played(e.audioUrl) && store.isAllowed(e.feedUrl)) return e;
        for (Episode q : lib.queue()) if (store.isAllowed(q.feedUrl)) return q;          // that one was finished: what was lined up after it
        return null;
    }

    void toggle() {
        if (Ui.compact(a) && !Ui.keypad(a) && a instanceof Base && !(a instanceof PlayerActivity)) Ui.tip(a, "miniswipe", "Swipe this bar sideways to skip", 2);
        PlayerService s = PlayerService.get();
        if (s != null && s.episode() != null) { Rows.toggle(a); return; }
        Episode e = last(a);
        if (e == null) Ui.toast(a, "Nothing to resume yet");
        else Rows.play(a, e);
    }

    private final Runnable run = this::runTitle;

    private void runTitle() { title.setSelected(true); }

    void open() { if (episode() != null) PlayerActivity.open(a); else Ui.toast(a, "Nothing is playing yet"); }

    void attach() { PlayerService.addListener(this); onStateChanged(); handler.removeCallbacks(tick); handler.post(tick); }

    void detach() { PlayerService.removeListener(this); handler.removeCallbacks(tick); }

    private void progress() {
        Episode e = episode();
        if (e == null) return;
        PlayerService s = PlayerService.get();
        long d = s != null && s.duration() > 0 ? s.duration() : e.durationMs();
        long p = s != null && s.duration() > 0 ? s.position() : new Store(a).position(e.audioUrl);
        bar.set(d > 0 ? p / (float) d : 0);
    }

    @Override public void onStateChanged() {
        Episode e = episode();
        if (e == null) { view.setVisibility(View.GONE); return; }
        view.setVisibility(View.VISIBLE);
        PlayerService s = PlayerService.get();
        if (!e.title.contentEquals(title.getText())) {
            title.setSelected(false);
            title.setText(e.title);
            title.removeCallbacks(run);
            title.postDelayed(run, 1500);
        }
        boolean playing = s != null && s.isPlaying(), loading = s != null && s.isPreparing();
        String err = s == null ? null : s.error();
        sub.setText(err != null ? s.trouble().equals(PlayerService.MOBILE_OFF) ? PlayerService.MOBILE_OFF : "Couldn't play. Tap to retry" : s != null && s.waiting() ? "Waiting for connection\u2026" : loading ? "Loading\u2026" : e.showTitle);
        Ui.setIcon(toggle, playing || loading ? R.drawable.ic_pause_fill : R.drawable.ic_play_arrow_fill, Ui.TEXT, playing || loading ? "Pause" : "Play");
        card.setContentDescription(err != null ? "Couldn't play " + e.title + ". Double tap to try again"
                : (s != null && s.waiting() ? "Waiting for connection: " : loading ? "Loading: " : playing ? "Now playing: " : "Paused: ") + e.title + ", " + e.showTitle);
        ImageLoader.load(a, e.art(), e.showTitle, art, Ui.dp(a, 42), (c, b) -> card.setBackground(Ui.round(a, Ui.mix(c, Ui.BG, 0.25f), 10)));
        progress();
    }
}
