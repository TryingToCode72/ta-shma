package app.kosherpods;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/** Home, Browse and Library. Only allowed shows ever appear. */
public class MainActivity extends Base {
    private final Tab[] tabs = new Tab[3];
    private FrameLayout host;
    private int current = -1, top;
    private boolean syncing;

    /** One bottom tab. */
    abstract static class Tab {
        final MainActivity a;
        View view;

        Tab(MainActivity a) { this.a = a; }

        abstract View build();

        /** Room for the status bar. */
        void inset(int px) { view.setPadding(0, px, 0, 0); }

        /** Data may have changed: redraw what differs. */
        abstract void refresh();

        /** The listener comes to this tab, or back to the app. */
        void arrive() { }

        /** Playback changed: cheap update only. */
        void tick() { }

        void scrollToTop() { }

        void menu() { }

        boolean back() { return false; }

        /** A number key this tab has its own use for. */
        boolean key(int code) { return false; }

        /** Where keypad focus starts. */
        View firstFocus() { return view; }

        /** Remembers scroll and keypad focus before a rebuild; run the result once the new views are in. */
        Runnable keep(final android.widget.ScrollView scroll, final android.view.ViewGroup box, final boolean take) {
            final View f = box.findFocus(), heard = Ui.reader(box.getContext()) ? Ui.read(box) : null;
            final Object heardTag = heard == null ? null : heard.getTag();
            final CharSequence heardWords = heard == null ? null : heard.getContentDescription();
            final Object tag = f == null ? null : f.getTag();
            final CharSequence was = f == null ? null : f.getContentDescription();
            final int section = f == null ? -1 : box.indexOfChild(box.getFocusedChild()), y = scroll.getScrollY();
            return () -> scroll.post(() -> {
                scroll.scrollTo(0, y);
                if (heard != null && !heard.isAttachedToWindow()) {             // TalkBack's place, too
                    View v = heardTag instanceof String ? box.findViewWithTag(heardTag) : null;
                    java.util.ArrayList<View> hits = new java.util.ArrayList<>();
                    if (v == null && heardWords != null && heardWords.length() > 0) box.findViewsWithText(hits, heardWords, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
                    Ui.standOn(v != null ? v : hits.isEmpty() ? null : hits.get(0));
                }
                if (f == null && !take || box.isInTouchMode()) return;
                View same = tag instanceof String ? box.findViewWithTag(tag) : null;
                if (same != null && same.requestFocus() || focusOn(box, was)) return;
                View near = section < 0 ? null : box.getChildAt(Math.min(section, box.getChildCount() - 1));     // it's gone: stay in that part
                if (near == null || !near.requestFocus(View.FOCUS_DOWN)) firstFocus().requestFocus(View.FOCUS_DOWN);
            });
        }

        /** MENU means something of the tab's own just now. */
        boolean ownMenu() { return false; }

        static boolean focusOn(android.view.ViewGroup box, CharSequence was) {
            if (was == null || was.length() == 0) return false;
            java.util.ArrayList<View> hits = new java.util.ArrayList<>();
            box.findViewsWithText(hits, was, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            for (View v : hits) if (was.toString().contentEquals(v.getContentDescription()) && v.requestFocus()) return true;
            return false;
        }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        PlayerService.createChannel(this);
        if (Store.ready()) { begin(b); return; }
        // the first time, the list of shows has to be read: not while Android waits for the screen
        LinearLayout wait = Ui.vertical(this);
        wait.setBackgroundColor(Ui.BG);
        wait.setPadding(0, Ui.dp(this, 90), 0, 0);
        wait.addView(Rows.skeleton(this, 8, true));
        setContentView(wait);
        Net.async(() -> { store.warm(); return 0; }, (n, e) -> {
            if (isFinishing() || isDestroyed()) return;
            begin(b);
            if (showing) { attach(); resumed(); }
        });
    }

    private boolean begun, showing;

    private void begin(Bundle b) {
        begun = true;
        if (!store.myShows().isEmpty()) askNotifications();         // new users are asked once they follow something
        tabs[NavBar.HOME] = new HomeTab(this);
        tabs[NavBar.BROWSE] = new BrowseTab(this);
        tabs[NavBar.LIBRARY] = new LibraryTab(this);
        host = new FrameLayout(this);
        frame(host, true, true);
        select(b != null ? b.getInt("tab") : tabIn(getIntent()));
        if (b == null && getIntent().getBooleanExtra("search", false)) ((BrowseTab) tabs[NavBar.BROWSE]).focusSearch();
        if (b == null) go(getIntent());
        try { Feeds.schedule(this); } catch (RuntimeException ignored) { }
        int left = lib.importLeft();
        if (b == null && left > 0 && !ImportActivity.running()) {
            lib.setImportLeft(left - 1);
            host.post(() -> Ui.snack(this, "The Pocket Casts import was cut off before it finished", "Open", () -> startActivity(new Intent(this, ImportActivity.class))));
        }
    }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("tab", Math.max(0, current)); }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (!begun) return;
        go(i);
        if (i.hasExtra("tab")) goTab(tabIn(i), i.getBooleanExtra("search", false));
    }

    private static int tabIn(Intent i) { return Math.max(0, Math.min(2, i.getIntExtra("tab", NavBar.HOME))); }

    /** Launcher shortcuts. */
    private void go(Intent i) {
        String to = i.getStringExtra("go");
        if (to == null) return;
        if (to.equals("search")) goTab(NavBar.BROWSE, true);
        else if (to.equals("new")) EpisodeListActivity.open(this, EpisodeListActivity.NEW);
        else if (to.equals("downloads")) EpisodeListActivity.open(this, EpisodeListActivity.DOWNLOADS);
        else if (to.equals("update")) { Update.Release r = Update.ready(this); if (r != null) Update.offer(this, r); }
        else if (to.equals("resume")) {
            PlayerService s = PlayerService.get();
            if (s != null && s.episode() != null) s.keepGoing(); else startService(new Intent(this, PlayerService.class).setAction(PlayerService.ACTION_LAST));
            PlayerActivity.open(this);
        }
    }

    /** The tab's own starting point while that is on the screen, not the buttons beside the greeting. */
    @Override protected View home() {
        if (current < 0) return null;
        View f = tabs[current].firstFocus();
        if (f == null) return firstIn(tabs[current].view);
        if (f instanceof android.widget.ListView) return firstIn(f);
        android.graphics.Rect r = new android.graphics.Rect();
        for (View c : f.getFocusables(View.FOCUS_DOWN)) if (c.isShown() && c.getHeight() > 0 && c.getGlobalVisibleRect(r) && r.height() >= c.getHeight()) return c;
        return firstIn(tabs[current].view);
    }

    @Override protected int tab() { return NavBar.HOME; }

    @Override protected void topInset(int px) { top = px; for (Tab t : tabs) if (t != null && t.view != null) t.inset(px); }

    @Override protected void goTab(int tab, boolean search) {
        if (tab == current && !search) {
            tabs[tab].scrollToTop();
            if (!host.isInTouchMode() && (nav == null || !nav.hasFocus())) tabs[tab].firstFocus().requestFocus(View.FOCUS_DOWN);
        }
        searching = search && tab != current;
        select(tab);
        if (search) ((BrowseTab) tabs[NavBar.BROWSE]).focusSearch();
    }

    /** Opens Browse on what this finds. */
    void look(String q) {
        searching = true;
        select(NavBar.BROWSE);
        ((BrowseTab) tabs[NavBar.BROWSE]).look(q);
    }

    private boolean searching;

    private void select(int tab) {
        if (tab == current) return;
        View keep = getCurrentFocus();
        boolean fromNav = keep != null && nav != null && nav.hasFocus();
        if (current >= 0) tabs[current].view.setVisibility(View.GONE);
        current = lit = tab;
        Tab t = tabs[tab];
        if (t.view == null) { t.view = t.build(); t.inset(top); host.addView(t.view, new FrameLayout.LayoutParams(-1, -1)); }
        t.view.setVisibility(View.VISIBLE);
        t.arrive();
        t.refresh();
        nav.select(tab);
        showStrip();
        if (!fromNav && !t.view.isInTouchMode()) t.view.post(() -> {
            // hiding the old tab makes Android focus whatever comes first (the search box), so choose again
            if (!searching && current == tab) t.firstFocus().requestFocus(View.FOCUS_DOWN);
            searching = false;
        });
    }

    void refresh() {
        if (current >= 0) { tabs[current].refresh(); showStrip(); }
        if (mini != null) mini.onStateChanged();
        if (new Library(this).lastFeedCheck() == 0) checkFeeds();       // just followed a show: fetch its episodes
    }

    boolean syncing() { return syncing; }

    void sync(final boolean manual) {
        if (syncing) return;
        syncing = true;
        if (current >= 0 && store.shows().isEmpty()) tabs[current].refresh();        // show that it is loading
        if (manual) Ui.toast(this, "Checking for new shows\u2026");
        Net.async(() -> Sync.run(MainActivity.this), (n, e) -> {
            syncing = false;
            if (isFinishing()) return;
            if (manual) Ui.toast(this, e != null ? "Couldn't update the list. Check your connection." : "List updated: " + Ui.count(n, "show"));
            PlayerService ps = PlayerService.get();
            if (ps != null && ps.show() != null && !store.isAllowed(ps.show().feedUrl)) ps.stopPlayback();
            refresh();
            checkFeeds();
        });
    }

    /** Android 13+ (Dumber OS is Android 14): new-episode alerts need this. */
    void askNotifications() {
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
    }

    /** New episodes are being looked for. */
    boolean feeding;

    void checkFeeds() {
        if (feeding || !Feeds.due(this) || store.myShows().isEmpty()) return;
        feeding = true;
        if (current == NavBar.HOME) tabs[current].refresh();
        Feeds.refresh(this, () -> { feeding = false; if (!isFinishing() && current >= 0) tabs[current].refresh(); });
    }

    @Override protected void onConnection() {
        if (current < 0) return;
        tabs[current].refresh();
        if (!offline && (store.shows().isEmpty() || Sync.due(this))) sync(false);
        if (!offline && !store.shows().isEmpty()) Titles.refresh(this, this::titled);
    }

    @Override protected boolean saysOffline() { return current == NavBar.HOME && ((HomeTab) tabs[NavBar.HOME]).saysOffline; }

    private void titled() { if (!isFinishing() && begun) refresh(); }

    /** Can the listener see this page now? */
    boolean showing() { return showing; }

    @Override public void onStateChanged() { if (current >= 0) tabs[current].tick(); }

    @Override protected void onResume() {
        super.onResume();
        showing = true;
        if (begun) resumed();
    }

    @Override protected void onPause() { showing = false; super.onPause(); }

    private void resumed() {
        if (current >= 0) tabs[current].arrive();
        refresh();
        if (Sync.due(this)) sync(false);
        else checkFeeds();
        if (!store.myShows().isEmpty()) Titles.refresh(this, this::titled);
        if (!Awake.offer(this)) Update.look(this, () -> { if (showing) Update.offerOnce(this); });
    }

    @Override protected void menu() {
        if (begun) tabs[current].menu();
    }

    @Override protected boolean rowMenu() { return begun && !tabs[current].ownMenu() && super.rowMenu(); }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (!begun) { super.onBackPressed(); return; }
        if (tabs[current].back()) return;
        if (current != NavBar.HOME) { select(NavBar.HOME); return; }
        super.onBackPressed();
    }

    @Override public boolean onKeyDown(int code, android.view.KeyEvent e) {
        if (!begun) return super.onKeyDown(code == android.view.KeyEvent.KEYCODE_BACK ? code : 0, e);
        if (!(getCurrentFocus() instanceof android.widget.EditText) && tabs[current].key(code)) return true;
        return super.onKeyDown(code, e);
    }

    @Override protected void updateList() { sync(true); }
}
