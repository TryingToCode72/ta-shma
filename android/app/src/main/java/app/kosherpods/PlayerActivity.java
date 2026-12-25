package app.kosherpods;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Full-screen player. The first screenful is the player; Up Next, chapters and notes sit below it. */
public class PlayerActivity extends Base {
    private ScrollView scroll;
    private LinearLayout first, below;
    private ImageView art, play, heart, sleep;
    private TextView from, title, showName, elapsed, remaining, speed, chapter, sleepLeft;
    private LinearLayout sleepBox;
    private Line seek;
    private boolean dragging, small;
    private ImageView more;                // amber while boost or trim silence is on
    private String said = "";              // small screen: trouble with the connection, shown in place of the show's name
    private String shownEpisode, shownBelow = "";
    private int color = Ui.CARD_HI, top;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() { progress(); handler.postDelayed(this, 500); }
    };

    static void open(Activity a) {
        a.startActivity(new Intent(a, PlayerActivity.class));
        a.overridePendingTransition(R.anim.up_in, R.anim.hold);
    }

    @Override public void finish() {
        super.finish();
        overridePendingTransition(R.anim.hold, R.anim.down_out);
    }

    /** Thin seek bar with a gap at each chapter. */
    private static final class Line extends SeekBar {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        List<PlayerService.Chapter> marks = new ArrayList<>();

        Line(Context c) {
            super(c);
            setThumbTintList(ColorStateList.valueOf(Ui.TEXT));
            setProgressTintList(ColorStateList.valueOf(0));
            setProgressBackgroundTintList(ColorStateList.valueOf(0));
            setBackground(null);
            setSplitTrack(false);
            int pad = Ui.dp(c, 8);
            int up = Math.max(Ui.dp(c, 10), (Ui.touch(c, Ui.compact(c) ? 40 : 48) - (getThumb() == null ? 0 : getThumb().getIntrinsicHeight())) / 2);        // the line is thin, what can be touched isn't
            setPadding(pad, up, pad, up);
        }

        /** TalkBack's swipe up and down: half a minute, not a twentieth of a long shiur. */
        @Override public boolean performAccessibilityAction(int action, Bundle b) {
            PlayerService s = PlayerService.get();
            if (s == null || s.duration() <= 0 || action != android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD && action != android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return super.performAccessibilityAction(action, b);
            s.seekTo((int) Math.max(0, Math.min(s.duration() - 1000, s.position() + (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 30_000 : -30_000))));
            return true;
        }

        @Override protected synchronized void onDraw(Canvas c) {
            float l = getPaddingLeft(), r = getWidth() - getPaddingRight(), y = getHeight() / 2f, h = Ui.dp(getContext(), isFocused() || isPressed() ? 3.2f : 2.2f);
            float x = getMax() > 0 ? l + (r - l) * getProgress() / getMax() : l;
            p.setColor(0x40FFFFFF);
            c.drawRoundRect(l, y - h, r, y + h, h, h, p);
            p.setColor(isFocused() && !isInTouchMode() ? Ui.ACCENT : Ui.TEXT);
            c.drawRoundRect(l, y - h, Math.max(l + 2 * h, x), y + h, h, h, p);
            p.setColor(0xFF10131A);
            if (getMax() > 0 && marks.size() < 40) for (PlayerService.Chapter m : marks) {
                float mx = l + (r - l) * m.startMs / getMax();
                if (m.startMs > 0 && mx < r) c.drawRect(mx - h / 2, y - h, mx + h / 2, y + h, p);
            }
            super.onDraw(c);
        }
    }

    /** Keeps its child square and as large as fits. */
    private static final class Square extends FrameLayout {
        Square(Context c) { super(c); }

        @Override protected void onMeasure(int w, int h) {
            super.onMeasure(w, h);
            int s = Math.min(getMeasuredWidth(), getMeasuredHeight());
            int spec = View.MeasureSpec.makeMeasureSpec(s, View.MeasureSpec.EXACTLY);
            getChildAt(0).measure(spec, spec);
        }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        small = Ui.compact(this);
        scroll = new Ui.Page(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setFillViewport(true);
        LinearLayout all = Ui.vertical(this);
        scroll.addView(all);
        first = Ui.vertical(this);
        all.addView(first, new LinearLayout.LayoutParams(-1, -2));

        // top bar. On the small screen the artwork rises between its two buttons, which leaves it a good deal bigger
        LinearLayout bar = Ui.horizontal(this);
        bar.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        float box = small ? 42 : 48;
        bar.addView(Ui.iconButton(this, R.drawable.ic_keyboard_arrow_down, "Close player", box, 28, Ui.TEXT, v -> finish()));
        from = Ui.lines(Ui.text(this, "", 13, Ui.TEXT, Ui.MEDIUM), 1);
        Ui.centered(from);
        from.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Square sq = new Square(this);
        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.roundCorners(this, art, small ? 8 : 12);
        sq.addView(art, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        if (small) {
            bar.setGravity(Gravity.TOP);
            bar.addView(sq, new LinearLayout.LayoutParams(0, -1, 1));
        } else bar.addView(from, Ui.weight(1));
        bar.addView(more = Ui.iconButton(this, R.drawable.ic_more_vert, "More options", box, 24, Ui.TEXT, v -> menu()));
        if (small) first.addView(bar, Ui.margins(this, Ui.fill(), 0, 9, 0, 8));
        else {
            first.addView(bar, Ui.matchWrap());
            first.addView(sq, Ui.margins(this, Ui.fill(), 24, 16, 24, 20));
        }

        int side = small ? 14 : 24;
        LinearLayout names = Ui.horizontal(this);
        LinearLayout t = Ui.vertical(this);
        title = Ui.lines(Ui.text(this, "", small ? 19 : 22, Ui.TEXT, Ui.BOLD), small ? 2 : 3);
        title.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        t.addView(title);
        showName = Ui.lines(Ui.text(this, "", small ? 13 : 15, 0xFFD5D9E2, Ui.REGULAR), 1);
        Ui.asButton(Ui.tap(showName, 6, v -> line()));
        showName.setGravity(Gravity.CENTER_VERTICAL);
        showName.setMinHeight(Ui.touch(this, small ? 36 : 44));
        t.addView(showName, Ui.wrap());
        names.addView(t, Ui.weight(1));
        heart = Ui.iconButton(this, R.drawable.ic_favorite, "Save episode", box, 25, Ui.TEXT, v -> toggleSaved());
        LinearLayout.LayoutParams hl = Ui.margins(this, (LinearLayout.LayoutParams) heart.getLayoutParams(), 6, 0, 0, 0);
        hl.gravity = Gravity.TOP;                 // stays put whatever the length of the title
        hl.topMargin = -Ui.dp(this, small ? 9 : 10);
        names.addView(heart, hl);
        names.setClipToPadding(false);
        first.addView(names, Ui.margins(this, Ui.matchWrap(), side, 0, side - 10, 0));

        chapter = Ui.lines(Ui.text(this, "", 13, Ui.TEXT, Ui.MEDIUM), 1);
        chapter.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
        chapter.setBackground(Ui.round(this, 0x26FFFFFF, 20));
        chapter.setGravity(Gravity.CENTER_VERTICAL);
        chapter.setMinHeight(Ui.touch(this, 40));
        chapter.setVisibility(View.GONE);
        Ui.tap(chapter, 20, v -> chapters());
        first.addView(chapter, Ui.margins(this, Ui.wrap(), side, 4, side, 0));

        seek = new Line(this);
        seek.setKeyProgressIncrement(15000);
        seek.setContentDescription("Position in episode");
        LinearLayout times = Ui.horizontal(this);
        if (!small) first.addView(seek, Ui.margins(this, Ui.matchWrap(), side - 8, 8, side - 8, 0));
        elapsed = Ui.text(this, "0:00", 12, 0xFFE4E7ED, Ui.MEDIUM);
        remaining = Ui.text(this, "", 12, 0xFFE4E7ED, Ui.MEDIUM);
        elapsed.setFontFeatureSettings("tnum");
        remaining.setFontFeatureSettings("tnum");
        times.addView(elapsed, small ? Ui.wrap() : Ui.weight(1));
        if (small) times.addView(seek, Ui.margins(this, Ui.weight(1), 2, 0, 2, 0));       // on one line with the times
        times.addView(remaining);
        first.addView(times, Ui.margins(this, Ui.matchWrap(), side, 0, side, 0));

        // speed, back, play, ahead, sleep
        LinearLayout controls = Ui.horizontal(this);
        controls.setGravity(Gravity.CENTER);
        speed = Ui.text(this, "1\u00d7", 17, Ui.TEXT, Ui.BOLD);
        speed.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        speed.setPadding(Ui.dp(this, 8), 0, 0, 0);
        Ui.asButton(Ui.tap(speed, 24, v -> speed()));
        controls.addView(speed, new LinearLayout.LayoutParams(0, Ui.touch(this, 48), 1));
        addWeighted(controls, skipButton(false));
        play = Ui.iconButton(this, R.drawable.ic_play_arrow_fill, "Play", Ui.tiny(this) ? 82 : small ? 58 : 72, Ui.tiny(this) ? 46 : small ? 36 : 44, Ui.ON_ACCENT, v -> mini().toggle());
        play.setBackground(Ui.round(this, Ui.ACCENT, 44));
        play.setForeground(Ui.focusOn(this, 44));
        controls.addView(play);
        addWeighted(controls, skipButton(true));
        sleepBox = Ui.vertical(this);
        sleepBox.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        sleepBox.setPadding(0, 0, Ui.dp(this, 6), 0);
        sleep = Ui.icon(this, R.drawable.ic_bedtime, 26, Ui.TEXT);
        sleepBox.addView(sleep);
        sleepLeft = Ui.cap(Ui.lines(Ui.text(this, "", 11, Ui.ACCENT, Ui.BOLD), 1), small ? 1f : 1.3f);
        sleepLeft.setVisibility(View.GONE);
        sleepBox.addView(sleepLeft);
        Ui.asButton(Ui.tap(sleepBox, 24, v -> sleep()));
        sleepBox.setContentDescription("Sleep timer");
        controls.addView(sleepBox, new LinearLayout.LayoutParams(0, Ui.touch(this, 48), 1));
        first.addView(controls, Ui.margins(this, Ui.matchWrap(), side - 8, small ? 2 : 14, side - 8, small ? 6 : 18));

        // Up Next, chapters, notes
        below = Ui.vertical(this);
        below.setPadding(small ? 0 : Ui.dp(this, 8), 0, small ? 0 : Ui.dp(this, 8), Ui.dp(this, 24));
        all.addView(below, Ui.matchWrap());

        // once the page is scrolled: what is playing, and the way out
        FrameLayout page = new FrameLayout(this);
        page.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        pin = Ui.horizontal(this);
        pin.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        pin.addView(quiet(Ui.iconButton(this, R.drawable.ic_keyboard_arrow_down, "Close player", box, 28, Ui.TEXT, v -> finish())));
        pinTitle = Ui.lines(Ui.text(this, "", 15, Ui.TEXT, Ui.BOLD), 1);
        Ui.cap(pinTitle, 1.3f);
        pin.addView(pinTitle, Ui.margins(this, Ui.weight(1), 4, 0, 4, 0));
        pinPlay = Ui.iconButton(this, R.drawable.ic_play_arrow_fill, "Play", box, 28, Ui.TEXT, v -> mini().toggle());
        pin.addView(quiet(pinPlay));
        pin.setClickable(true);
        pin.setVisibility(View.GONE);
        page.addView(pin, new FrameLayout.LayoutParams(-1, -2));
        scroll.getViewTreeObserver().addOnScrollChangedListener(() -> {
            boolean on = first.getHeight() > 0 && scroll.getScrollY() > names.getTop() + names.getHeight() / 2;
            if (on == (pin.getVisibility() == View.VISIBLE)) return;
            pin.setVisibility(on ? View.VISIBLE : View.GONE);
            scroll.setFadingEdgeLength(on ? Ui.touch(this, 52) : Ui.dp(this, small ? 10 : 16));           // keeps the row the keypad chooses clear of the bar
        });
        frame(page, false, false);
        final int peek = (int) (Ui.dp(this, small ? 34 : 74) * Math.max(1f, getResources().getConfiguration().fontScale));
        scroll.addOnLayoutChangeListener((v, l, tt, r, bb, ol, ot, or, ob) -> {
            int want = bb - tt - scroll.getPaddingTop() - peek;
            ViewGroup.LayoutParams lp = first.getLayoutParams();
            // on tall phones the artwork would float in a gap: give that room to Up Next instead
            int spare = sq.getHeight() - sq.getWidth() - Ui.dp(this, 16);
            if (trim == 0 && spare > 0 && want > 0 && lp.height == want && first.getHeight() == want) trim = spare;
            want -= trim;
            if (want <= 0 || lp.height == want) return;
            final boolean opening = lp.height < 0;
            lp.height = want;
            first.post(() -> {
                first.setLayoutParams(lp);
                // before this the artwork was full size and the buttons below the screen, so only now is there a right place to look
                if (opening) scroll.post(() -> { scroll.scrollTo(0, 0); play.requestFocus(); });
            });
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean user) {
                if (!user) return;
                elapsed.setText(Ui.time(p));
                remaining.setText("-" + Ui.time(sb.getMax() - p));
                if (dragging && !keyed) return;
                dragging = keyed = true;            // keypad left/right: go there once the key is let go
                handler.removeCallbacks(keySeek);
                handler.postDelayed(keySeek, 350);
            }
            private int was;
            private Episode in;
            @Override public void onStartTrackingTouch(SeekBar sb) { was = sb.getProgress(); in = episode(); handler.removeCallbacks(keySeek); keyed = false; dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                dragging = false;
                jump(in, was);                 // a brush of the thumb must not cost the place
            }
        });
        onStateChanged();
    }

    private LinearLayout pin;
    private TextView pinTitle;
    private ImageView pinPlay;

    /** For the thumb only: the keypad has 0 and 5 for these. */
    private static ImageView quiet(ImageView v) { v.setFocusable(false); return v; }

    private int trim;
    private boolean keyed;
    private final Runnable keySeek = () -> { dragging = keyed = false; seekTo(seek.getProgress()); };
    private int held, heldFrom;                 // 1 / 3 held down: how far to go, and from where
    private final long opened = android.os.SystemClock.uptimeMillis();

    @Override protected View home() { return scroll.getScrollY() < Ui.dp(this, 40) ? play : firstIn(scroll); }

    @Override protected boolean repeats(int code) { return super.repeats(code) || code == KeyEvent.KEYCODE_1 || code == KeyEvent.KEYCODE_3; }

    /** Two minutes, and half a minute more for every moment the key stays down. Shown on the bar, done on release. */
    private void hold(int dir, int repeat) {
        if (repeat > 0 && held == 0) return;                                        // held since the screen before
        if (repeat == 0) { heldFrom = seek.getProgress(); heldIn = episode(); }
        held += dir * (repeat == 0 ? 120_000 : 30_000);
        dragging = true;
        int p = Math.max(0, Math.min(seek.getMax(), heldFrom + held));
        seek.setProgress(p);
        elapsed.setText(Ui.time(p));
        remaining.setText("-" + Ui.time(seek.getMax() - p));
    }

    private void release() {
        if (held == 0) return;
        held = 0;
        dragging = false;
        jump(heldIn, heldFrom);
    }

    private Episode heldIn;

    /** To where the bar was put, in the episode it was put for, with a way back. Never quite to the end: a slip must not finish it. */
    private void jump(final Episode in, final int from) {
        Episode now = episode();
        if (in == null || now == null || !in.audioUrl.equals(now.audioUrl)) { progress(); return; }          // the next one started meanwhile
        int to = seek.getProgress();
        if (seek.getMax() > 60_000) to = Math.min(to, Math.max(from, seek.getMax() - 5000));
        seekTo(to);
        if (Math.abs(to - from) <= 60_000) return;
        Ui.snack(this, "Moved to " + Ui.time(to), "Go back", () -> {
            Episode on = episode();
            if (on != null && on.audioUrl.equals(in.audioUrl)) { seekTo(from); return; }
            store.setPlayed(in.audioUrl, false);
            store.setPosition(in.audioUrl, Math.max(1, from));
            Rows.play(this, in);
        });
    }

    private MiniPlayer hidden;

    /** Used for its "resume the last episode" logic; never shown here. */
    private MiniPlayer mini() { if (hidden == null) hidden = new MiniPlayer(this); return hidden; }

    /** Height of the clock and signs above the page. */
    int clock() { return top; }

    @Override protected void topInset(int px) { top = px; scroll.setPadding(0, px, 0, 0); pin.setPadding(pin.getPaddingLeft(), px, pin.getPaddingRight(), 0); pin.setBackgroundColor(Ui.mix(Ui.BG, color, 0.5f)); }

    private void addWeighted(LinearLayout row, View v) {
        FrameLayout f = new FrameLayout(this);
        f.addView(v, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        row.addView(f, Ui.weight(1));
    }

    /** Circular arrow with the number of seconds inside. */
    private View skipButton(final boolean ahead) {
        int glyph = Ui.tiny(this) ? 46 : small ? 34 : 40;          // on the Atom the number would be six pixels high
        int sec = ahead ? lib.skipFwdSec() : lib.skipBackSec();
        FrameLayout f = new FrameLayout(this);
        ImageView i = Ui.icon(this, R.drawable.ic_replay, glyph, Ui.TEXT);
        if (ahead) i.setScaleX(-1f);
        int box = Math.max(Ui.dp(this, small ? 46 : 54), Ui.touch(this, 48));
        f.addView(i, new FrameLayout.LayoutParams(Ui.dp(this, glyph), Ui.dp(this, glyph), Gravity.CENTER));
        TextView n = Ui.text(this, String.valueOf(sec), sec > 99 ? 8 : 11, Ui.TEXT, Ui.BOLD);
        n.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(this, glyph * 0.28f));
        FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        nl.topMargin = Ui.dp(this, glyph * 0.074f);
        f.addView(n, nl);
        f.setMinimumWidth(box);
        f.setMinimumHeight(box);
        f.setContentDescription((ahead ? "Skip ahead " : "Skip back ") + sec + " seconds");
        n.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Ui.asButton(Ui.tap(f, 27, v -> skip(ahead ? lib.skipFwdSec() : -lib.skipBackSec())));
        f.setOnLongClickListener(v -> {                      // two minutes, as with 1 and 3 on a keypad
            Episode in = episode();
            if (in == null || seek.getMax() < 1000) return false;
            int from = seek.getProgress();
            seek.setProgress(Math.max(0, Math.min(seek.getMax(), from + (ahead ? 120_000 : -120_000))));
            jump(in, from);
            return true;
        });
        return f;
    }

    private Episode episode() {
        PlayerService s = PlayerService.get();
        if (s != null && s.episode() != null) return s.episode();
        if (PlayerService.pendingEpisode != null) return PlayerService.pendingEpisode;
        return MiniPlayer.last(this);
    }

    /** Moves in the loaded episode or, before anything is loaded, moves the place it will start from. */
    private void seekTo(int ms) {
        PlayerService s = PlayerService.get();
        Episode e = episode();
        if (s != null && s.episode() != null) s.seekTo(ms);
        else if (e != null) { long d = e.durationMs(); store.setPosition(e.audioUrl, (int) Math.max(1, d > 0 ? Math.min(ms, d - 1000) : ms)); progress(); }
    }

    private void skip(int sec) {
        PlayerService s = PlayerService.get();
        Episode e = episode();
        if (s != null && s.episode() != null) s.seekBy(sec * 1000);
        else if (e != null) seekTo(store.position(e.audioUrl) + sec * 1000);
    }

    /** Next or previous chapter; without chapters, a plain skip. */
    private void chapter(int by) {
        PlayerService s = PlayerService.get();
        if (s != null && s.chapter(by)) { int c = s.currentChapter(); if (c >= 0) Ui.toast(this, s.chapters().get(c).title); }
        else skip(by > 0 ? lib.skipFwdSec() : -lib.skipBackSec());
    }

    /** The line under the title does what it says: the chapter opens the chapters, trouble is tried again, the name opens the show. */
    private void line() {
        PlayerService s = PlayerService.get();
        if (small && s != null && s.error() != null) Rows.toggle(this);
        else if (small && s != null && s.currentChapter() >= 0 && said.isEmpty()) chapters();
        else openShow();
    }

    private void openShow() {
        Episode e = episode();
        Show s = e == null ? null : store.find(e.feedUrl);
        if (s != null) Rows.open(this, s);
    }

    private void toggleSaved() {
        Episode e = episode();
        if (e == null) return;
        Menus.toggleSaved(this, e);
        onStateChanged();
    }

    private void speed() {
        Episode e = episode();
        final Show show = e == null ? null : store.find(e.feedUrl);
        if (show == null) return;
        Pickers.speed(this, "Speed for " + show.name(), lib.speedFor(show.feedUrl), lib.showSpeed(show.feedUrl) > 0, v -> {
            lib.setShowSpeed(show.feedUrl, v);
            PlayerService s = PlayerService.get();
            if (s != null && s.show() != null && s.show().key().equals(show.key())) s.setSpeed(lib.speedFor(show.feedUrl)); else onStateChanged();
        });
    }

    private void sleep() {
        final PlayerService s = PlayerService.get();
        if (s == null || s.episode() == null) { Ui.toast(this, "Start playing first, then set the timer"); return; }
        Pickers.sleep(this, s.sleepLabel(), m -> {
            if (m == Pickers.ADD_FIVE) { s.addSleep(5); Ui.toast(this, "5 minutes added"); return; }
            s.setSleep(m); Ui.toast(this, m == 0 ? "Sleep timer off" : m < 0 ? "Stopping after this episode" : "Stopping in " + m + " minutes"); });
    }

    private void chapters() {
        PlayerService s = PlayerService.get();
        if (s == null) return;
        List<PlayerService.Chapter> ch = s.chapters();
        if (ch.isEmpty()) { Ui.toast(this, "This episode has no chapters"); return; }
        Sheet sh = new Sheet(this).title("Chapters");
        int now = s.currentChapter();
        for (int i = 0; i < ch.size(); i++) {
            final PlayerService.Chapter c = ch.get(i);
            sh.row(0, c.title, Ui.time(c.startMs) + "  ", i == now, () -> { PlayerService p = PlayerService.get(); if (p != null) p.seekTo((int) c.startMs); });
        }
        sh.show();
    }

    @Override protected void menu() {
        final PlayerService s = PlayerService.get();
        final Episode e = episode();
        if (e == null) return;
        Sheet m = new Sheet(this).header(e.art(), e.title, e.showTitle);
        m.row(R.drawable.ic_queue_music, "Up Next", lib.queue().size() + "  ", false, () -> startActivity(new Intent(this, QueueActivity.class)));
        if (s != null) {
            m.row(R.drawable.ic_volume_up, "Volume boost", s.boost() ? "On" : "Off", false, () -> toggleBoost(s));
            m.row(R.drawable.ic_graphic_eq, "Trim silence", s.trimSilence() ? "On" : "Off", false, this::toggleTrim);
        }
        m.row(lib.isSaved(e.audioUrl) ? R.drawable.ic_favorite_fill : R.drawable.ic_favorite, lib.isSaved(e.audioUrl) ? "Remove from Saved" : "Save episode", this::toggleSaved);
        m.row(R.drawable.ic_library_music, "Add to playlist\u2026", () -> Menus.playlist(this, e, () -> { }));
        int dl = Downloads.state(this, e.audioUrl);
        m.row(dl == Downloads.DONE ? R.drawable.ic_delete : R.drawable.ic_download, dl == Downloads.DONE ? "Delete download" : dl == Downloads.NONE || dl == Downloads.FAILED ? "Download" : "Cancel download", () -> Menus.toggleDownload(this, e));
        m.row(R.drawable.ic_podcasts, "Go to show", this::openShow);
        if (s != null && !s.chapters().isEmpty()) m.row(R.drawable.ic_format_list_bulleted, "Chapters", this::chapters)
                .row(R.drawable.ic_skip_next_fill, "Next chapter", () -> chapter(1)).row(R.drawable.ic_skip_previous_fill, "Previous chapter", () -> chapter(-1));       // last, so the number keys of the others stay the same
        final long at = s != null && s.duration() > 0 ? s.position() : 0;
        m.row(R.drawable.ic_share, "Share", () -> {
            if (at <= 60000) { Menus.share(this, e, 0); return; }
            new Sheet(this).title("Share episode").row(R.drawable.ic_replay, "From the start", () -> Menus.share(this, e, 0)).row(R.drawable.ic_schedule, "From " + Ui.time(at), () -> Menus.share(this, e, at)).show();
        });
        if (Ui.keypad(this)) m.row(R.drawable.ic_keyboard, "Keypad shortcuts", this::keys);
        if (s != null) m.row(R.drawable.ic_stop_fill, "Stop and close", () -> { s.stopPlayback(); finish(); });
        m.show();
    }

    private void keys() {
        new Sheet(this).title("Keypad shortcuts").message("5  Play or pause\n4 / 6  Skip back / ahead\nHold 4 / 6  Previous / next chapter\n1 / 3  Back / ahead 2 minutes, hold for more\n2  Speed\n7  Sleep timer\n8  Volume boost\n9  Up Next\n\u2217  Trim silence\n#  Chapters\n0  Close the player\nMenu  More options\n\nIn lists\n1 / 2 / 3  Home, Browse, Library\n4 / 6  A page up / down, hold for the top / end\n7  Clear or remove\n8  Undo\n9  Up Next, hold to add an episode\n0  Player\n\u2217  Search").show();
    }

    private boolean signed;

    private void chapterSign(boolean on) {
        android.graphics.drawable.Drawable d = on ? getDrawable(R.drawable.ic_format_list_bulleted).mutate() : null;
        if (d != null) { d.setBounds(0, 0, Ui.dp(this, 15), Ui.dp(this, 15)); d.setTint(0xFFD5D9E2); }
        showName.setCompoundDrawablePadding(Ui.dp(this, 6));
        showName.setCompoundDrawablesRelative(d, null, null, null);
        showName.setContentDescription(on ? "Chapter: " + showName.getText() + ", see all" : null);
    }

    private void toggleBoost(PlayerService s) {
        s.setBoost(!s.boost());
        Ui.toast(this, s.boost() ? "Volume boost on for this show" : "Volume boost off for this show");
    }

    private void toggleTrim() {
        PlayerService s = PlayerService.get();
        if (s == null) return;
        s.setTrimSilence(!s.trimSilence());
        Ui.toast(this, s.trimSilence() ? "Trim silence on for this show" : "Trim silence off for this show");
    }

    @Override public void onStateChanged() {
        if (title == null) return;
        PlayerService s = PlayerService.get();
        Episode e = episode();
        if (e == null) {
            title.setText("Nothing playing");
            showName.setText("Pick an episode to start");
            play.setAlpha(0.4f);
            return;
        }
        play.setAlpha(1f);
        if (!e.audioUrl.equals(shownEpisode)) {
            shownEpisode = e.audioUrl;
            title.setText(e.title);
            title.setMaxLines(2);
            float big = getResources().getConfiguration().fontScale, less = small && big > 1.4f ? 1.4f / big : 1f;            // so that all of it fits
            Ui.fit(title, (small ? 19 : 22) * less, (small ? 16 : 18) * less, big >= 1.3f ? 5 : 3);
            pinTitle.setText(e.title);
            showName.setText(e.showTitle);
            ImageLoader.load(this, e.art(), e.showTitle, art, 720, (c, b) -> {
                color = c;
                scroll.setBackground(Tint.wash(c, 0.95f));
                pin.setBackgroundColor(Ui.mix(Ui.BG, c, 0.5f));
            });
            scroll.scrollTo(0, 0);
        }
        from.setText(Downloads.state(this, e.audioUrl) == Downloads.DONE ? "Playing from downloads" : "Now playing");
        boolean playing = s != null && s.isPlaying(), loading = s != null && s.isPreparing();
        Ui.setIcon(play, playing || loading ? R.drawable.ic_pause_fill : R.drawable.ic_play_arrow_fill, Ui.ON_ACCENT, loading && android.os.Build.VERSION.SDK_INT < 30 ? "Loading, pause" : playing || loading ? "Pause" : "Play");
        Ui.setIcon(pinPlay, playing || loading ? R.drawable.ic_pause_fill : R.drawable.ic_play_arrow_fill, Ui.TEXT, playing || loading ? "Pause" : "Play");
        if (android.os.Build.VERSION.SDK_INT >= 30) play.setStateDescription(loading ? "Loading" : null);
        play.setImageAlpha(loading ? 110 : 255);
        if (s != null && s.waiting()) from.setText("Waiting for connection\u2026");
        if (s != null && s.error() != null) from.setText(s.trouble());
        String word = small && s != null && (s.waiting() || s.error() != null) ? from.getText().toString() : "";
        if (!word.isEmpty() && !word.equals(said)) title.announceForAccessibility(word);
        said = word;
        boolean set = s != null && (s.boost() || s.trimSilence());
        Ui.setIcon(more, R.drawable.ic_more_vert, set ? Ui.ACCENT : Ui.TEXT, !set ? "More options" : "More options. " + (s.boost() ? "Volume boost is on. " : "") + (s.trimSilence() ? "Trim silence is on" : ""));
        showName.setTextColor(s != null && s.error() != null && small ? Ui.RED : 0xFFD5D9E2);
        from.setTextColor(s != null && s.error() != null ? Ui.RED : Ui.TEXT);
        speed.setText(Pickers.speed(s != null && s.episode() != null ? s.speed() : lib.speedFor(e.feedUrl)));
        speed.setContentDescription("Speed " + speed.getText());
        speed.setTextColor("1\u00d7".contentEquals(speed.getText()) ? Ui.TEXT : Ui.ACCENT);
        boolean saved = lib.isSaved(e.audioUrl);
        Ui.setIcon(heart, saved ? R.drawable.ic_favorite_fill : R.drawable.ic_favorite, saved ? Ui.ACCENT : Ui.TEXT, saved ? "Remove from Saved" : "Save episode");
        seek.marks = s == null ? new ArrayList<>() : s.chapters();
        fillBelow(e, s);
        progress();
    }

    private void fillBelow(final Episode e, PlayerService s) {
        List<Episode> q = lib.queue();
        int ch = s == null ? 0 : s.chapters().size();
        Episode after = s == null ? null : s.nextInShow();
        List<Episode> next = new ArrayList<>();
        for (Episode x : q) if (store.isAllowed(x.feedUrl) && next.size() < 3) next.add(x);
        StringBuilder is = new StringBuilder(e.audioUrl).append('/').append(ch).append('/').append(e.description.length());
        if (next.isEmpty() && after != null) is.append('/').append(after.audioUrl).append(Downloads.state(this, after.audioUrl));
        for (Episode x : next) is.append('/').append(x.audioUrl).append(Downloads.state(this, x.audioUrl)).append(store.played(x.audioUrl));
        String now = is.toString();                 // only what is shown here: the notes can be long
        if (now.equals(shownBelow)) return;
        shownBelow = now;
        final View had = below.getFocusedChild();
        final int row = had == null ? -1 : below.indexOfChild(had);
        if (row >= 0) below.post(() -> {        // keep the keypad's place when an item above or below changes
            View v = below.getChildAt(Math.min(row, below.getChildCount() - 1));
            if (v == null || !v.requestFocus(View.FOCUS_DOWN)) play.requestFocus();
        });
        below.removeAllViews();
        marks.clear();
        marked = -1;
        below.addView(Shelf.header(this, "Up Next", null, v -> startActivity(new Intent(this, QueueActivity.class))));
        if (next.isEmpty() && after != null) {
            TextView t = Ui.text(this, "Next from this show", 13, Ui.SUBTLE, Ui.REGULAR);
            t.setPadding(Ui.edge(this), 0, Ui.edge(this), 0);
            below.addView(t);
            below.addView(Rows.episode(this, null, after, true, null, this::onStateChanged));
        } else if (next.isEmpty()) {
            TextView t = Ui.text(this, "Nothing queued. Add episodes and they'll play one after another.", 14, Ui.SUBTLE, Ui.REGULAR);
            t.setPadding(Ui.edge(this), 0, Ui.edge(this), 0);
            t.setLineSpacing(0, 1.2f);
            below.addView(t);
        } else for (final Episode x : next) {
            View r = Rows.episode(this, null, x, true, null, this::onStateChanged);
            ((Rows.Holder) r.getTag()).icon2.setVisibility(View.GONE);
            r.setOnClickListener(v -> Rows.play(this, x));
            below.addView(r);
        }
        if (ch > 0) {
            below.addView(Shelf.header(this, "Chapters", null, v -> chapters()), Shelf.gapAbove(this));
            int from = Math.max(0, Math.min(s.currentChapter() - 1, ch - 5));               // around the one playing
            marksFrom = from;
            for (int i = from; i < Math.min(from + 5, ch); i++) {
                final PlayerService.Chapter c = s.chapters().get(i);
                LinearLayout r = chapterRow(this, c, v -> { PlayerService p = PlayerService.get(); if (p != null) p.seekTo((int) c.startMs); });
                marks.add((TextView) r.getChildAt(0));
                below.addView(r);
            }
        }
        if (!e.description.isEmpty()) {
            below.addView(Shelf.header(this, "About this episode", null, null), Shelf.gapAbove(this));
            String m = Rows.meta(this, store, e, true);
            TextView d = Ui.text(this, m, 13, Ui.SUBTLE, Ui.REGULAR);
            d.setPadding(Ui.edge(this), 0, Ui.edge(this), Ui.dp(this, 8));
            below.addView(d);
            LinearLayout n = Ui.vertical(this);
            Notes.fill(this, n, e);
            below.addView(n, Ui.matchWrap());
        }
    }

    private final List<TextView> marks = new ArrayList<>();
    private int marksFrom, marked = -1;

    static LinearLayout chapterRow(Activity a, PlayerService.Chapter c, View.OnClickListener l) {
        LinearLayout r = Ui.horizontal(a);
        r.setMinimumHeight(Ui.touch(a, 44));
        r.setPadding(Ui.edge(a), Ui.dp(a, 6), Ui.edge(a), Ui.dp(a, 6));
        r.addView(Ui.lines(Ui.text(a, c.title, 15, Ui.TEXT, Ui.MEDIUM), 2), Ui.weight(1));
        r.addView(Ui.text(a, Ui.time(c.startMs), 13, Ui.SUBTLE, Ui.REGULAR), Ui.margins(a, Ui.wrap(), 12, 0, 0, 0));
        Ui.asButton(Ui.tap(r, 10, l));
        Ui.rowFocus(r);
        return r;
    }

    private void progress() {
        PlayerService s = PlayerService.get();
        Episode e = episode();
        if (e == null) return;
        long d = s != null && s.duration() > 0 ? s.duration() : e.durationMs();
        long p = s != null && s.duration() > 0 ? s.position() : store.position(e.audioUrl);
        if (!dragging && d > 0) {
            if (seek.getMax() != (int) d) { seek.setMax((int) d); seek.setKeyProgressIncrement(15000); }      // setMax resets the step
            seek.setProgress((int) p);
            if (android.os.Build.VERSION.SDK_INT >= 30) seek.setStateDescription(Ui.length(p) + " of " + Ui.length(d));
            else { String at = "Position in episode, " + Ui.length(p) + " of " + Ui.length(d); if (!at.contentEquals(seek.getContentDescription())) seek.setContentDescription(at); }
            elapsed.setText(Ui.time(p));
            remaining.setText("-" + Ui.time(d - p));
        } else if (!dragging) {
            elapsed.setText(s != null && s.isPreparing() ? "Loading\u2026" : "0:00");
            remaining.setText("");
        }
        int c = s == null ? -1 : s.currentChapter();
        if (c != marked) { marked = c; for (int i = 0; i < marks.size(); i++) marks.get(i).setTextColor(i + marksFrom == c ? Ui.ACCENT : Ui.TEXT); }
        chapter.setVisibility(c >= 0 && !small ? View.VISIBLE : View.GONE);
        if (c >= 0) chapter.setText(s.chapters().get(c).title);
        if (small) { String l = !said.isEmpty() ? said : c >= 0 ? s.chapters().get(c).title : e.showTitle; boolean on = said.isEmpty() && c >= 0; if (on != signed || !l.contentEquals(showName.getText())) { showName.setText(l); chapterSign(signed = on); } }     // no room for both
        String sl = s == null ? "" : s.sleepLabel();
        sleep.setImageTintList(ColorStateList.valueOf(sl.isEmpty() ? Ui.TEXT : Ui.ACCENT));
        sleepLeft.setVisibility(sl.isEmpty() ? View.GONE : View.VISIBLE);
        sleepLeft.setText(sl.startsWith("End") ? "End" : sl);
        int left = sl.indexOf(':') < 0 ? 0 : sl.split(":").length == 3 ? 60 * Integer.parseInt(sl.split(":")[0]) + Integer.parseInt(sl.split(":")[1]) : Integer.parseInt(sl.split(":")[0]);
        if (small && left > 59) sleepLeft.setText(left + "m");              // hours, minutes and seconds would not fit
        String say = "Sleep timer, " + (sl.isEmpty() ? "off" : sl.startsWith("End") ? "stops after this episode" : left < 1 ? "less than a minute left" : Ui.count(left, "minute") + " left");
        if (!say.contentEquals(sleepBox.getContentDescription())) sleepBox.setContentDescription(say);
    }

    @Override protected void onResume() {
        super.onResume();
        onStateChanged();
        handler.removeCallbacks(ticker);
        handler.post(ticker);
        if (small && Ui.keypad(this)) handler.postDelayed(() -> { if (hasWindowFocus() && episode() != null) Ui.tip(this, "playerkeys", "2 changes the speed, 7 sets the sleep timer", 3); }, 1800);
        // re-check shortly in case the service was just being created
        handler.postDelayed(this::onStateChanged, 300);
    }

    @Override protected void onPause() {
        if (keyed) keySeek.run();
        release();
        handler.removeCallbacksAndMessages(null);
        super.onPause();
    }

    // pulled down on the first screen, the player follows the finger and closes
    private float downY, downX;
    private boolean fromTop, pulling;

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        float dy = e.getRawY() - downY;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downY = e.getRawY();
                downX = e.getRawX();
                pulling = false;
                int[] at = new int[2];
                seek.getLocationOnScreen(at);
                fromTop = scroll.getScrollY() == 0 && e.getRawY() < at[1];
                break;
            }
            case MotionEvent.ACTION_MOVE:
                if (!pulling && fromTop && dy > Ui.dp(this, 14) && dy > 2 * Math.abs(e.getRawX() - downX)) {
                    pulling = true;
                    MotionEvent c = MotionEvent.obtain(e);
                    c.setAction(MotionEvent.ACTION_CANCEL);       // whatever was touched is not pressed any more
                    super.dispatchTouchEvent(c);
                    c.recycle();
                }
                if (pulling) { root.setTranslationY(Math.max(0, dy)); return true; }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!pulling) break;
                pulling = false;
                if (e.getActionMasked() == MotionEvent.ACTION_UP && dy > Ui.dp(this, 110)) finish();
                else root.animate().translationY(0).setDuration(160).start();
                return true;
            default: break;
        }
        return super.dispatchTouchEvent(e);
    }

    /** Keypad: 5 play/pause, 4/6 skip, 1/3 two minutes, 2 speed, 7 sleep, 8 boost, 9 Up Next, 0 close, * trim, # chapters. */
    @Override public boolean onKeyDown(int code, KeyEvent e) {
        PlayerService s = PlayerService.get();
        if (code == KeyEvent.KEYCODE_5 || code == KeyEvent.KEYCODE_SPACE) { mini().toggle(); return true; }
        if (code == KeyEvent.KEYCODE_9) { if (e.getRepeatCount() == 0) startActivity(new Intent(this, QueueActivity.class)); return true; }
        if (code == KeyEvent.KEYCODE_MENU) { if (!rowMenu()) menu(); return true; }
        if (code == KeyEvent.KEYCODE_0) { if (android.os.SystemClock.uptimeMillis() - opened >= 700) finish(); return true; }       // the key that opened it
        if (code == KeyEvent.KEYCODE_4 || code == KeyEvent.KEYCODE_6) { if (e.getRepeatCount() == 0) e.startTracking(); return true; }   // acts on release; held = chapter
        if (code == KeyEvent.KEYCODE_1) { if (seek.getMax() > 1000) hold(-1, e.getRepeatCount()); else skip(-120); return true; }
        if (code == KeyEvent.KEYCODE_3) { if (seek.getMax() > 1000) hold(1, e.getRepeatCount()); else skip(120); return true; }
        if (code == KeyEvent.KEYCODE_2) { speed(); return true; }
        if (code == KeyEvent.KEYCODE_7) { sleep(); return true; }
        if (s != null) {
            switch (code) {
                case KeyEvent.KEYCODE_8: if (android.os.SystemClock.uptimeMillis() - Ui.undoGone > 1500) toggleBoost(s); return true;
                case KeyEvent.KEYCODE_STAR: toggleTrim(); return true;
                case KeyEvent.KEYCODE_POUND: chapters(); return true;
                default: break;
            }
        }
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_POUND) { if (s == null) Ui.toast(this, "Start playing first"); return true; }
        return super.onKeyDown(code, e);
    }

    @Override public boolean onKeyLongPress(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_4 || code == KeyEvent.KEYCODE_6) { chapter(code == KeyEvent.KEYCODE_6 ? 1 : -1); return true; }
        return super.onKeyLongPress(code, e);
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_1 || code == KeyEvent.KEYCODE_3) { release(); return true; }
        if (code == KeyEvent.KEYCODE_4 || code == KeyEvent.KEYCODE_6) {
            if (e.isTracking() && !e.isCanceled()) skip(code == KeyEvent.KEYCODE_6 ? lib.skipFwdSec() : -lib.skipBackSec());
            return true;
        }
        return super.onKeyUp(code, e);
    }
}
