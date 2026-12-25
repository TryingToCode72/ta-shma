package app.kosherpods;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Bottom sheet used for every menu, picker and question. On a keypad, 1-9 choose a row directly. */
final class Sheet {
    private final Activity a;
    private final Dialog d;
    private final LinearLayout box, body;
    private final MaxScroll scroll;
    private final List<View> rows = new ArrayList<>();
    private View first;
    private LinearLayout buttons;

    Sheet(Activity a) {
        this.a = a;
        d = new Dialog(a, R.style.TaShma_Sheet);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);          // the title is still spoken by TalkBack
        box = new Pull(a);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1A1F2A);
        float r = Ui.dp(a, 20);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(bg);
        box.setClipToOutline(true);
        View grip = new View(a);
        grip.setBackground(Ui.round(a, 0x40FFFFFF, 2));
        LinearLayout.LayoutParams g = new LinearLayout.LayoutParams(Ui.dp(a, 36), Ui.dp(a, 4));
        g.gravity = Gravity.CENTER_HORIZONTAL;
        g.topMargin = Ui.dp(a, 8);
        g.bottomMargin = Ui.dp(a, 6);
        box.addView(grip, g);
        body = Ui.vertical(a);
        body.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 10));
        scroll = new MaxScroll(a);
        scroll.addView(body);
    }

    /** The sheet can be pulled down to close it, once its list is at the top. */
    private final class Pull extends LinearLayout {
        private float fromX, fromY;
        private boolean pulling;

        Pull(Activity a) { super(a); setOrientation(VERTICAL); }

        @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { fromX = e.getRawX(); fromY = e.getRawY(); pulling = false; }
            else if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE && scroll.getScrollY() == 0) {
                float dy = e.getRawY() - fromY;
                pulling = dy > android.view.ViewConfiguration.get(a).getScaledTouchSlop() * 0.8f && dy > 1.5f * Math.abs(e.getRawX() - fromX);
            }
            return pulling;
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            float dy = Math.max(0, e.getRawY() - fromY);
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN: return true;
                case android.view.MotionEvent.ACTION_MOVE: setTranslationY(dy); return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    if (dy > Math.min(getHeight() / 3f, Ui.dp(a, 140))) d.dismiss(); else animate().translationY(0).setDuration(150).start();
                    return true;
                default: return super.onTouchEvent(e);
            }
        }
    }

    private static final class MaxScroll extends ScrollView {
        MaxScroll(Activity a) {
            super(a);
            setVerticalScrollBarEnabled(false);
            setFocusable(false);
            setVerticalFadingEdgeEnabled(true);
            setFadingEdgeLength(Ui.dp(a, 30));
        }

        @Override public int getSolidColor() { return 0xFF1A1F2A; }

        @Override protected float getTopFadingEdgeStrength() { return 0; }

        @Override protected void onMeasure(int w, int h) {
            int max = getResources().getDisplayMetrics().heightPixels * 66 / 100;
            super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(max, View.MeasureSpec.AT_MOST));
            ViewGroup in = (ViewGroup) getChildAt(0);
            if (in == null || in.getMeasuredHeight() <= max) return;
            // end in the middle of a row, so it's plain that there is more below
            int y = 0, best = max;
            for (int i = 0; i < in.getChildCount(); i++) {
                int row = in.getChildAt(i).getMeasuredHeight(), half = y + row * 55 / 100;
                if (half > max) break;
                if (i > 0) best = half;
                y += row;
            }
            super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(best, View.MeasureSpec.EXACTLY));
        }
    }

    Sheet title(String s) {
        d.setTitle(s);
        TextView t = Ui.lines(Ui.text(a, s, 18, Ui.TEXT, Ui.BOLD), 2);
        t.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), Ui.dp(a, 8));
        box.addView(t, Ui.matchWrap());
        return this;
    }

    /** Artwork, title and subtitle, as on Spotify's episode menu. */
    Sheet header(String image, String title, String sub) {
        d.setTitle(title);
        LinearLayout h = Ui.horizontal(a);
        h.setPadding(Ui.dp(a, 20), Ui.dp(a, 6), Ui.dp(a, 20), Ui.dp(a, 10));
        ImageView art = Ui.art(a, 48, 6);
        ImageLoader.load(a, image, sub.isEmpty() ? title : sub, art, Ui.dp(a, 48));
        h.addView(art);
        LinearLayout t = Ui.vertical(a);
        t.addView(Ui.lines(Ui.text(a, title, 15, Ui.TEXT, Ui.BOLD), 2));
        if (!sub.isEmpty()) t.addView(Ui.lines(Ui.text(a, sub, 13, Ui.SUBTLE, Ui.REGULAR), 1), Ui.margins(a, Ui.matchWrap(), 0, 3, 0, 0));
        h.addView(t, Ui.margins(a, Ui.weight(1), 12, 0, 0, 0));
        box.addView(h, Ui.matchWrap());
        View line = new View(a);
        line.setBackgroundColor(0x1AFFFFFF);
        box.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return this;
    }

    Sheet message(String s) {
        TextView t = Ui.text(a, s, 15, Ui.SUBTLE, Ui.REGULAR);
        t.setLineSpacing(0, 1.25f);
        t.setPadding(Ui.dp(a, 20), 0, Ui.dp(a, 20), Ui.dp(a, 8));
        t.setFocusable(true);                 // lets the arrow keys scroll long text
        if (first == null) reading = t;
        body.addView(t, Ui.matchWrap());
        return this;
    }

    private View reading;

    /** Where the keypad starts. */
    Sheet focus(View v) { first = v; return this; }

    Sheet view(View v) {
        body.addView(v, Ui.margins(a, Ui.matchWrap(), 20, 6, 20, 6));
        if (first == null && v.isFocusable()) first = v;
        return this;
    }

    /** Number keys given out by hand, for sheets where buttons as well as rows have one. */
    private java.util.Map<Integer, View> keys;
    private int digit = -1;

    Sheet key(int n, View v) { if (keys == null) keys = new java.util.HashMap<>(); keys.put(n, v); return this; }

    /** The key of the next row. */
    Sheet numbered(int n) { digit = n; return key(n, null); }

    Sheet row(int icon, String label, Runnable r) { return row(icon, label, null, false, r); }

    /** value is small text on the right; on draws the row in amber with a tick. */
    Sheet row(int icon, String label, String value, boolean on, final Runnable r) {
        LinearLayout l = Ui.horizontal(a);
        l.setMinimumHeight(Math.max(Ui.dp(a, 50), Ui.touch(a, 44)));
        l.setPadding(Ui.dp(a, 20), Ui.dp(a, 6), Ui.dp(a, 20), Ui.dp(a, 6));
        if (icon != 0) {
            ImageView i = Ui.icon(a, icon, 22, on ? Ui.ACCENT : Ui.TEXT);
            l.addView(i);
        }
        TextView t = Ui.lines(Ui.text(a, label, 15, on ? Ui.ACCENT : Ui.TEXT, on ? Ui.BOLD : Ui.MEDIUM), 2);
        l.addView(t, Ui.margins(a, Ui.weight(1), icon != 0 ? 16 : 0, 0, 8, 0));
        if (value != null) l.addView(Ui.text(a, value, 13, Ui.SUBTLE, Ui.REGULAR));
        if (on) l.addView(Ui.icon(a, R.drawable.ic_check, 20, Ui.ACCENT));
        int n = keys == null ? rows.size() < 9 ? rows.size() + 1 : -1 : digit;
        if (n >= 0 && Ui.compact(a) && Ui.keypad(a)) {
            TextView key = Ui.keycap(a, String.valueOf(n));
            l.addView(key, Ui.margins(a, (LinearLayout.LayoutParams) key.getLayoutParams(), 12, 0, 0, 0));
        }
        if (keys != null && digit >= 0) keys.put(digit, l);
        digit = -1;
        Ui.asButton(Ui.tap(l, 10, v -> { d.dismiss(); r.run(); }));
        Ui.rowFocus(l);
        l.setSelected(on);
        body.addView(l, Ui.matchWrap());
        rows.add(l);
        if (on || first == null) first = l;
        return this;
    }

    /** Main button at the bottom, next to Cancel. */
    Sheet action(String yes, final Runnable r) {
        buttons = Ui.horizontal(a);
        buttons.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), Ui.dp(a, 16));
        TextView no = Ui.button(a, "Cancel", v -> d.dismiss());
        TextView ok = Ui.primary(a, yes, v -> { d.dismiss(); r.run(); });
        buttons.addView(no, Ui.margins(a, Ui.weight(1), 0, 0, 6, 0));
        buttons.addView(ok, Ui.margins(a, Ui.weight(1), 6, 0, 0, 0));
        if (first == null) first = ok;
        return this;
    }

    private boolean settled;

    private void start() { if (!first.isFocused() && !first.isInTouchMode()) first.requestFocus(); }

    /**
     * On Android 9 a window now and then isn't told that it has the focus, and then hears no key at all, not even Back.
     * Giving the focus away for a moment and taking it again puts that right.
     */
    private void listen(final int tries) {
        if (android.os.Build.VERSION.SDK_INT > 28 || !d.isShowing() || box.hasWindowFocus() || tries == 0 || a.isFinishing() || a.isDestroyed() || !box.isAttachedToWindow()) return;
        android.util.Log.i("TaShma", "Sheet without focus, asking again");
        final Window w = d.getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        box.postDelayed(() -> { if (d.isShowing() && !a.isDestroyed() && box.isAttachedToWindow()) { w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE); box.postDelayed(() -> listen(tries - 1), 600); } }, 60);
    }

    void dismiss() { d.dismiss(); }

    Sheet onClose(Runnable r) { d.setOnDismissListener(x -> r.run()); return this; }

    Sheet show() {
        if (a.isFinishing() || a.isDestroyed()) return this;
        if (first == null) first = reading;
        box.addView(scroll, Ui.matchWrap());
        if (buttons != null) box.addView(buttons, Ui.matchWrap());
        d.setContentView(box);
        d.setCanceledOnTouchOutside(true);
        d.setOnKeyListener((dd, code, e) -> {
            if (e.getAction() != KeyEvent.ACTION_DOWN || d.getCurrentFocus() instanceof android.widget.EditText) return false;
            if (keys != null && code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
                View v = keys.get(code - KeyEvent.KEYCODE_0);
                if (v != null && e.getRepeatCount() == 0) v.performClick();
                return true;
            }
            if ((code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) && e.getRepeatCount() == 0 && rows.size() > 5) {          // round from one end to the other
                View f = d.getCurrentFocus(), next = f == null ? null : f.focusSearch(code == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : View.FOCUS_DOWN);
                if (f != null && (next == null || next == f)) { rows.get(code == KeyEvent.KEYCODE_DPAD_UP ? rows.size() - 1 : 0).requestFocus(); return true; }
            }
            int n = code - KeyEvent.KEYCODE_1;
            if (n >= 0 && n < 9 && e.getRepeatCount() > 0) return true;       // still held from the screen before
            if (n >= 0 && n < 9 && n < rows.size()) { rows.get(n).performClick(); return true; }
            return false;
        });
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0));
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels, Ui.dp(a, 520)), WindowManager.LayoutParams.WRAP_CONTENT);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        w.setDimAmount(0.6f);
        w.setNavigationBarColor(0xFF1A1F2A);
        d.show();
        box.postDelayed(() -> listen(3), 300);
        if (first != null) {
            first.requestFocus();
            // Android picks a view of its own when the window gets the focus, so choose again after that
            box.getViewTreeObserver().addOnWindowFocusChangeListener(has -> { if (has && !settled) { settled = true; box.post(this::start); } });
            box.post(() -> { if (first.getParent() == body) scroll.scrollTo(0, Math.max(0, first.getTop() - scroll.getHeight() / 3)); });
        }
        return this;
    }
}
