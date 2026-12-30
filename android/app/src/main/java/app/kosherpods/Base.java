package app.kosherpods;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared frame: content, mini player and (on normal phones) the bottom tabs, drawn edge to edge. */
abstract class Base extends Activity implements PlayerService.Listener {
    protected Store store;
    protected Library lib;
    protected LinearLayout root;
    protected MiniPlayer mini;
    protected NavBar nav;
    private View content;
    /** No connection at all. Screens redraw when it changes. */
    static boolean offline;
    /** One of our screens is in front. */
    static boolean front;
    private TextView strip;
    private android.net.ConnectivityManager.NetworkCallback net;

    private void checkOnline() {
        boolean off = !Downloads.online(this);
        boolean changed = off != offline;
        offline = off;
        if (changed) onConnection();
        showStrip();
    }

    /** The page itself already says that there is no connection. */
    protected boolean saysOffline() { return false; }

    protected final void showStrip() { if (strip != null) strip.setVisibility(offline && !saysOffline() ? View.VISIBLE : View.GONE); }

    /** The connection came or went. */
    protected void onConnection() { onDownloads(); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        lib = new Library(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (android.os.Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    protected void frame(View content, boolean withMini, boolean withNav) {
        this.content = content;
        root = Ui.vertical(this);
        root.setBackgroundColor(Ui.BG);
        // the content fades out just above the bars instead of being cut off
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        box.addView(content, new android.widget.FrameLayout.LayoutParams(-1, -1));
        if (withMini) {
            View fade = new View(this);
            fade.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.BG & 0xFFFFFF, Ui.BG}));
            box.addView(fade, new android.widget.FrameLayout.LayoutParams(-1, Ui.dp(this, Ui.compact(this) ? 10 : 24), android.view.Gravity.BOTTOM));
        }
        root.addView(box, Ui.fill());
        final LinearLayout bars = Ui.vertical(this);
        if (withMini) {
            strip = Ui.text(this, "You're offline  \u00b7  See downloads", 13, Ui.TEXT, Ui.MEDIUM);
            Ui.centered(strip);
            strip.setBackground(Ui.round(this, Ui.CARD_HI, 10));
            strip.setMinHeight(Ui.touch(this, Ui.compact(this) ? 38 : 44));
            Ui.asButton(Ui.tap(strip, 10, v -> EpisodeListActivity.open(this, EpisodeListActivity.DOWNLOADS)));
            strip.setVisibility(offline ? View.VISIBLE : View.GONE);
            bars.addView(strip, Ui.margins(this, Ui.matchWrap(), 8, 2, 8, 2));
            mini = new MiniPlayer(this);
            bars.addView(mini.view, Ui.matchWrap());
        }
        if (withNav) {
            if (tab() >= 0) lit = tab();
            nav = new NavBar(this, tab() >= 0 ? tab() : lit);
            bars.addView(nav, Ui.matchWrap());
        }
        root.addView(bars, Ui.matchWrap());
        if (withMini && !withNav) mini.view.setPadding(mini.view.getPaddingLeft(), mini.view.getPaddingTop(), mini.view.getPaddingRight(), Ui.dp(this, Ui.compact(this) ? 6 : 8));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            topInset(in.getSystemWindowInsetTop());
            // while something is typed on a small screen, what is found needs the room more than the player and the tabs do
            boolean typing = Ui.compact(this) && in.getSystemWindowInsetBottom() > getResources().getDisplayMetrics().heightPixels / 5;
            if ((bars.getVisibility() == View.GONE) != typing) bars.setVisibility(typing ? View.GONE : View.VISIBLE);
            v.setPadding(in.getSystemWindowInsetLeft(), 0, in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });
        setContentView(root);
        // the first key after a touch: start from what is on the screen, not from the Back button
        root.getViewTreeObserver().addOnTouchModeChangeListener(touch -> {
            if (touch) return;
            final Runnable start = () -> { if (!(getCurrentFocus() instanceof EditText)) focusHome(); };
            root.post(start);
            root.postDelayed(start, 80);                    // a list may choose a row of its own as it is laid out again
        });
    }

    @Override protected void attachBaseContext(android.content.Context c) { super.attachBaseContext(Ui.readable(c)); }

    /** Where the keypad starts on this screen. */
    protected View home() { return firstIn(content); }

    protected final void focusHome() { View v = root.isInTouchMode() ? null : home(); if (v != null) v.requestFocus(); }

    /** The first thing in the page itself, below its title bar, that can be chosen and is in full view. */
    static View firstIn(View v) {
        if (v == null || !v.isShown() || v instanceof android.widget.HorizontalScrollView) return null;
        android.graphics.Rect r = new android.graphics.Rect();
        if (v instanceof android.widget.ListView) {
            android.widget.ListView l = (android.widget.ListView) v;
            for (int i = 0; i < l.getChildCount(); i++) {
                View c = l.getChildAt(i);
                if (c.isFocusable() && c.getTop() >= l.getPaddingTop()) return c;
            }
            return null;
        }
        if (v instanceof android.widget.ScrollView) {
            for (View c : v.getFocusables(View.FOCUS_DOWN)) if (c != v && c.getHeight() > 0 && c.getGlobalVisibleRect(r) && r.height() >= c.getHeight()) return c;
            return null;
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View c = firstIn(((ViewGroup) v).getChildAt(i)); if (c != null) return c; }
        return null;
    }

    /** The bottom tab last used: pages opened from it keep it lit. */
    static int lit = 0;

    /** Which bottom tab is lit on this screen, or -1. */
    protected int tab() { return -1; }

    /** Height of the status bar. Screens whose colour runs underneath it override this. */
    protected void topInset(int px) { content.setPadding(0, px, 0, 0); }

    int bottomBarHeight() {
        int h = root == null ? 0 : root.getPaddingBottom();
        if (mini != null && mini.view.getVisibility() == View.VISIBLE) h += mini.view.getHeight();
        if (nav != null) h += nav.getHeight();
        if (strip != null && strip.getVisibility() == View.VISIBLE) h += strip.getHeight();
        return h;
    }

    /** Back arrow, title and room for buttons on the right. */
    protected LinearLayout topBar(String title, View... buttons) {
        LinearLayout bar = Ui.horizontal(this);
        ImageView back = Ui.iconButton(this, R.drawable.ic_arrow_back, "Back", v -> finish());
        int in = Ui.edge(this) - back.getPaddingLeft();             // the arrow stands on the margin of the page, whatever the size of its button
        bar.setPadding(Math.max(0, in), Ui.dp(this, 2), Math.max(0, in), Ui.dp(this, 2));
        bar.addView(back);
        if (in < 0) { ((LinearLayout.LayoutParams) back.getLayoutParams()).leftMargin = in; bar.setClipToPadding(false); }
        TextView t = Ui.lines(Ui.text(this, title, Ui.tiny(this) ? 16 : Ui.compact(this) ? 18 : 20, Ui.TEXT, Ui.BOLD), Ui.tiny(this) ? 2 : 1);
        if (Ui.tiny(this)) t.setMaxLines(1);
        if (Ui.tiny(this)) { Ui.cap(t, 1.3f); Ui.fit(t, 16, 14, 2); }
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        bar.addView(t, Ui.margins(this, Ui.weight(1), 6, 0, 6, 0));
        for (View v : buttons) bar.addView(v);
        return bar;
    }

    @Override public void onStateChanged() { }

    /** A download moved on or finished: redraw its row. */
    protected void onDownloads() { }

    /** False once this page's show has been taken off the list. */
    protected boolean stillAllowed() { return true; }

    private boolean wasBusy;
    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (!stillAllowed()) { finish(); return; }
            boolean busy = Downloads.busy(Base.this);
            if (busy || wasBusy) onDownloads();
            wasBusy = busy;
            root.postDelayed(this, busy ? 1500 : 3000);
        }
    };

    protected final void attach() {
        if (root != null) { root.removeCallbacks(watch); root.postDelayed(watch, 1500); }
        if (mini != null) mini.attach();
    }

    @Override protected void onResume() {
        super.onResume();
        front = true;
        attach();
        PlayerService.addListener(this);
        checkOnline();
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        net = new android.net.ConnectivityManager.NetworkCallback() {
            private void look() { Net.MAIN.postDelayed(() -> { if (net == this) checkOnline(); }, 500); }
            @Override public void onAvailable(android.net.Network n) { look(); }
            @Override public void onLost(android.net.Network n) { look(); }
        };
        try { cm.registerNetworkCallback(new android.net.NetworkRequest.Builder().addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), net); }
        catch (RuntimeException e) { net = null; }                    // some phones allow only so many
    }

    @Override protected void onPause() {
        front = false;
        if (net != null) try { ((android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(net); } catch (RuntimeException ignored) { }
        net = null;
        if (root != null) root.removeCallbacks(watch);
        if (mini != null) mini.detach();
        PlayerService.removeListener(this);
        super.onPause();
    }

    /** MENU key: the screen's "more" menu. */
    protected void menu() { }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int c = e.getKeyCode();
        if (c >= KeyEvent.KEYCODE_DPAD_UP && c <= KeyEvent.KEYCODE_DPAD_CENTER || c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_POUND)
            if ((e.getSource() & android.view.InputDevice.SOURCE_KEYBOARD) != 0) Ui.sawKeypad(this);
        boolean digit = c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_POUND, typing = getCurrentFocus() instanceof EditText;
        if (digit && !typing && e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() > 0 && !repeats(c)) return true;                    // one press, one action
            if (c == KeyEvent.KEYCODE_8 && Ui.undo(this)) return true;
        }
        if ((c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN) && e.getAction() == KeyEvent.ACTION_DOWN && root != null) root.post(() -> Ui.uncover(this));
        return super.dispatchKeyEvent(e);
    }

    /** Keys that may be held down. */
    protected boolean repeats(int code) { return code == KeyEvent.KEYCODE_4 || code == KeyEvent.KEYCODE_6 || code == KeyEvent.KEYCODE_9; }

    /** 4 and 6: a screenful up or down in long lists. */
    private boolean page(View v, boolean down) {
        if (v == null || v.getVisibility() != View.VISIBLE) return false;
        if (v instanceof android.widget.ListView) {
            if (!v.hasFocus()) { View f = firstIn(v); if (f != null) f.requestFocus(); }          // it turns the page only from one of its rows
            v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, down ? KeyEvent.KEYCODE_PAGE_DOWN : KeyEvent.KEYCODE_PAGE_UP));
            return true;
        }
        if (v instanceof android.widget.HorizontalScrollView) return false;
        if (v instanceof android.widget.ScrollView) { ((android.widget.ScrollView) v).pageScroll(down ? View.FOCUS_DOWN : View.FOCUS_UP); return true; }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (page(((ViewGroup) v).getChildAt(i), down)) return true;
        return false;
    }

    /** 4 and 6 held down: to the very top or the end. */
    private boolean end(View v, final boolean down) {
        if (v == null || v.getVisibility() != View.VISIBLE || v instanceof android.widget.HorizontalScrollView) return false;
        if (v instanceof android.widget.ListView) {
            final android.widget.ListView l = (android.widget.ListView) v;
            l.setSelection(down ? l.getCount() - 1 : 0);
            l.post(() -> {
                if (!down) { top(); return; }
                for (int i = l.getChildCount() - 1; i >= 0; i--) if (l.getChildAt(i).requestFocus()) return;
            });
            return true;
        }
        if (v instanceof android.widget.ScrollView) {
            final android.widget.ScrollView sc = (android.widget.ScrollView) v;
            sc.fullScroll(down ? View.FOCUS_DOWN : View.FOCUS_UP);
            return true;
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (end(((ViewGroup) v).getChildAt(i), down)) return true;
        return false;
    }

    /** After going to the top of a list. */
    protected void top() { focusHome(); }

    /** The episode of the highlighted row or card. */
    private Episode chosen() {
        View f = getCurrentFocus();
        return f != null && f.getTag(R.id.episode) instanceof Episode ? (Episode) f.getTag(R.id.episode) : null;
    }

    /** 9 held down on an episode adds it to Up Next, or takes it out. */
    @Override public boolean onKeyLongPress(int code, KeyEvent e) {
        Episode ep = code == KeyEvent.KEYCODE_9 ? chosen() : null;
        if (ep == null) return super.onKeyLongPress(code, e);
        Menus.toggleQueue(this, ep);
        onDownloads();
        return true;
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        if (code != KeyEvent.KEYCODE_9 || !e.isTracking() || e.isCanceled()) return super.onKeyUp(code, e);
        startActivity(new Intent(this, QueueActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        return true;
    }

    /** MENU on something that has a menu of its own opens that one. */
    protected boolean rowMenu() {
        View f = getCurrentFocus();
        return f != null && !f.isInTouchMode() && f.isLongClickable() && f.performLongClick();
    }

    /** Works on every list screen: * search, 5 play/pause, 0 player, MENU more. */
    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (getCurrentFocus() instanceof EditText) return super.onKeyDown(code, e);
        switch (code) {
            case KeyEvent.KEYCODE_STAR: case KeyEvent.KEYCODE_SEARCH: goTab(NavBar.BROWSE, true); return true;
            case KeyEvent.KEYCODE_5: if (mini != null) mini.toggle(); return true;
            case KeyEvent.KEYCODE_0: if (mini != null) mini.open(); return true;
            case KeyEvent.KEYCODE_1: goTab(NavBar.HOME, false); return true;
            case KeyEvent.KEYCODE_2: goTab(NavBar.BROWSE, false); return true;
            case KeyEvent.KEYCODE_3: goTab(NavBar.LIBRARY, false); return true;
            case KeyEvent.KEYCODE_9: if (e.getRepeatCount() == 0) e.startTracking(); return true;          // acts when let go
            case KeyEvent.KEYCODE_POUND: updateList(); return true;
            case KeyEvent.KEYCODE_4: case KeyEvent.KEYCODE_6:
                if (e.getRepeatCount() == 0) page(content, code == KeyEvent.KEYCODE_6); else if (e.getRepeatCount() == 1) end(content, code == KeyEvent.KEYCODE_6);
                return true;
            case KeyEvent.KEYCODE_MENU: if (!rowMenu()) menu(); return true;
            default: return super.onKeyDown(code, e);
        }
    }

    /** Key #: fetch the allowed list now. */
    protected void updateList() {
        Ui.toast(this, "Checking for new shows\u2026");
        Net.async(() -> Sync.run(this), (n, e) -> {
            if (isFinishing()) return;
            Ui.toast(this, e != null ? "Couldn't update the list. Check your connection." : "List updated: " + Ui.count(n, "show"));
            PlayerService.dropIfNotAllowed();
        });
    }

    protected void goTab(int tab, boolean search) {
        startActivity(new Intent(this, MainActivity.class).putExtra("tab", tab).putExtra("search", search)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    static ViewGroup.LayoutParams full() {
        return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
