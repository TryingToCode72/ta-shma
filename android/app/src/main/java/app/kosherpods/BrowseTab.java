package app.kosherpods;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;

/** Search over allowed shows (and episodes of followed ones), and topic tiles. */
final class BrowseTab extends MainActivity.Tab {
    private EditText field;
    private FrameLayout below;
    private ScrollView tiles;
    private LinearLayout tileBox;
    private ListView results;
    private View none;
    private String shown = "";
    /** Show or Episode or String (a heading). */
    private final Rows.Adapter<Object> adapter = new Rows.Adapter<Object>() {
        @Override View row(View convert, Object o, int pos) {
            if (o instanceof Show) return Rows.show(a, convert, (Show) o, null, v -> { remember(); Rows.open(a, (Show) o); }, () -> search());
            if (o instanceof Episode) {
                View v = Rows.episode(a, convert, (Episode) o, true, null, () -> search());
                v.setOnClickListener(x -> { remember(); Rows.playOrOpen(a, (Episode) o); });
                return v;
            }
            String t = (String) o;
            if (t.equals(LOOK)) return look();
            return Shelf.header(a, t, null, t.startsWith(MORE) ? v -> { allEpisodes = true; remember(); search(); } : null);
        }
        @Override String id(Object o) { return o instanceof Show ? "s" + ((Show) o).key() : o instanceof Episode ? "e" + ((Episode) o).audioUrl : (String) o; }
        @Override public boolean isEnabled(int i) { return super.isEnabled(i) || i < items.size() && items.get(i) instanceof String && (((String) items.get(i)).startsWith(MORE) || items.get(i).equals(LOOK)); }
        @Override public int getViewTypeCount() { return 3; }
        @Override public int getItemViewType(int i) { return items.get(i) instanceof Show ? 0 : items.get(i) instanceof Episode ? 1 : 2; }
    };

    BrowseTab(MainActivity a) { super(a); }

    @Override View build() {
        LinearLayout root = Ui.vertical(a);
        if (!Ui.compact(a)) {
            LinearLayout head = Ui.horizontal(a);
            head.setPadding(Ui.edge(a), Ui.dp(a, 8), Ui.dp(a, 6), Ui.dp(a, 4));
            head.setMinimumHeight(Ui.dp(a, 60));
            head.addView(Ui.heading(a, "Browse"), Ui.weight(1));
            root.addView(head, Ui.matchWrap());
        }
        field = Ui.field(a, Ui.keypad(a) ? "Shows or episodes (\u2217)" : "Shows, hosts or episodes");
        FrameLayout bar = Ui.searchBox(a, field);
        root.addView(bar, Ui.margins(a, Ui.matchWrap(), Ui.compact(a) ? 14 : 16, 4, Ui.compact(a) ? 14 : 16, 8));

        below = new FrameLayout(a);
        tiles = new Ui.Page(a);
        tileBox = Ui.vertical(a);
        tileBox.setPadding(0, 0, 0, Ui.dp(a, 20));
        tiles.addView(tileBox);
        below.addView(tiles, new FrameLayout.LayoutParams(-1, -1));
        results = Rows.list(a);
        results.setAdapter(adapter);
        results.setVisibility(View.GONE);
        below.addView(results, new FrameLayout.LayoutParams(-1, -1));
        root.addView(below, Ui.fill());

        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int f) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { field.removeCallbacks(search); field.postDelayed(search, 120); }
        });
        field.setOnEditorActionListener((v, id, e) -> { remember(); keyboard(false); results.requestFocus(); return true; });
        // down from the box goes to the first result
        field.setOnKeyListener((v, code, e) -> {
            if (code == android.view.KeyEvent.KEYCODE_STAR && field.getText().length() == 0) return true;   // the "search" key, not a letter
            if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN && e.getAction() == android.view.KeyEvent.ACTION_DOWN && results.getVisibility() == View.VISIBLE) {
                keyboard(false);
                results.requestFocus();
                return true;
            }
            return false;
        });
        final List<Show> all = a.store.shows();
        finder.execute(() -> { for (Show s : all) { s.folded(); s.foldedTitle(); } });        // so the first letter typed is as quick as the rest
        return root;
    }

    private final Runnable search = this::search;
    private String helped = "";
    private final Runnable alone = () -> { String q = field.getText().toString().trim(); if (q.equals(this.searched) && !q.equals(this.looked) && !q.equals(helped) && field.isAttachedToWindow() && a.hasWindowFocus()) { helped = q; lookFurther(true); } };

    @Override View firstFocus() { return tiles.getVisibility() == View.VISIBLE ? tileBox : results; }

    /** Search for this, as if it had been typed. */
    void look(String q) {
        field.setText(q);
        field.setSelection(q.length());
        field.removeCallbacks(search);
        search();
        keyboard(false);
        land = results.getVisibility() == View.VISIBLE && results.requestFocus() ? "" : q.trim();
    }

    private String land = "";      // words whose first result takes the highlight once there is one

    void focusSearch() {
        field.requestFocus();
        field.selectAll();
        field.postDelayed(() -> keyboard(true), 80);
    }

    private void keyboard(boolean on) {
        InputMethodManager im = (InputMethodManager) a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (on) im.showSoftInput(field, 0); else im.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    private void remember() {
        String q = field.getText().toString().trim();
        if (q.length() > 1) a.lib.addSearch(q);
    }

    private static final String MORE = "See all ", LOOK = "Look in more shows";
    private String looked = "";

    private View look() {
        LinearLayout r = Ui.horizontal(a);
        r.setPadding(Ui.edge(a), 0, Ui.edge(a), 0);
        r.setMinimumHeight(Ui.touch(a, 48));
        r.addView(Ui.icon(a, R.drawable.ic_search, 22, Ui.SUBTLE));
        r.addView(Ui.lines(Ui.text(a, Titles.has(a) ? "Look for older episodes too" : "Look for episodes in more shows", 15, Ui.TEXT, Ui.MEDIUM), 2), Ui.margins(a, Ui.weight(1), 14, 0, 0, 0));
        Ui.asButton(Ui.tap(r, 10, v -> lookFurther(false)));
        Ui.rowFocus(r);
        return r;
    }

    /** Reads the feeds of the best matching shows that were never opened, so their episodes can be found too. */
    private void lookFurther(final boolean quiet) {
        final String q = field.getText().toString().trim();
        looked = q;
        if (!quiet) {
            land = q;
            remember();
            Ui.toast(a, "Looking in more shows\u2026");
            search();
        }
        final android.content.Context app = a.getApplicationContext();
        further.execute(() -> {
            if (quiet && !q.equals(searched)) return;               // typed on
            Store st = new Store(app);
            Titles.now(app);
            java.util.LinkedHashSet<Show> in = new java.util.LinkedHashSet<>(Search.shows(st.shows(), q));
            for (String w : q.split(" ")) if (w.length() > 2) in.addAll(Search.shows(st.shows(), w));
            in.addAll(st.popular(150));
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
            int n = 0, left = 0;
            for (final Show s : in) if (!EpisodeIndex.has(app, s)) left++;
            final boolean all = left <= 15;
            for (final Show s : in) if (n < 15 && !EpisodeIndex.has(app, s)) { n++; pool.execute(() -> { try { FeedParser.load(app, s.feedUrl); } catch (Throwable ignored) { } }); }
            pool.shutdown();
            try { pool.awaitTermination(40, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            final List<Episode> l = EpisodeIndex.find(app, st, q, 100);
            Net.MAIN.post(() -> {
                if (a.isFinishing() || !q.equals(field.getText().toString().trim())) return;
                int more = l.size() - found.size();
                found = l;
                if (!all) looked = "";                // there are others to look in after these
                search();
                if (!quiet) Ui.toast(a, more > 0 ? Ui.count(more, "more episode") + " found" : "Nothing more found");
            });
        });
    }
    private static final java.util.concurrent.ExecutorService finder = java.util.concurrent.Executors.newSingleThreadExecutor(), further = java.util.concurrent.Executors.newSingleThreadExecutor();      // reading feeds must not hold up typing
    private volatile String searched = "";
    private String drawn = "";
    private Runnable say = () -> { };
    private List<Episode> found = new ArrayList<>();
    private boolean allEpisodes;

    private void search() {
        String q = field.getText().toString().trim();
        tiles.setVisibility(q.isEmpty() ? View.VISIBLE : View.GONE);
        if (none != null) { below.removeView(none); none = null; }
        if (q.isEmpty()) { results.setVisibility(View.GONE); fillTiles(); return; }
        List<Object> out = new ArrayList<>();
        List<Show> shows = Search.shows(a.store.shows(), q);
        if (!q.equals(searched)) {
            searched = q;
            found = new ArrayList<>();
            allEpisodes = false;
            final android.content.Context app = a.getApplicationContext();
            finder.execute(() -> {
                if (!q.equals(searched)) return;                    // typed on
                final List<Episode> l = EpisodeIndex.find(app, new Store(app), q, 100);
                Net.MAIN.post(() -> { 
                    if (!q.equals(searched) || a.isFinishing()) return;
                    if (!l.isEmpty()) { found = l; search(); }
                    // hardly anything, and the listener stopped typing: look in more shows by itself, where it costs nothing
                    field.removeCallbacks(alone);
                    if (l.size() < 5 && q.length() > 3 && !Base.offline && Downloads.onWifi(a)) field.postDelayed(alone, 2500);
                });
            });
        }
        for (java.util.Iterator<Episode> it = found.iterator(); it.hasNext(); ) if (!a.store.isAllowed(it.next().feedUrl)) it.remove();      // blocked meanwhile
        final int max = allEpisodes ? 100 : 5;
        List<Episode> eps = found.size() > max ? found.subList(0, max) : found;
        if (!shows.isEmpty()) out.add("Shows");
        final int top = Ui.compact(a) ? 2 : 6;                 // so that an episode shows without scrolling
        out.addAll(eps.isEmpty() || shows.size() <= top ? shows : shows.subList(0, top));
        if (!eps.isEmpty()) {
            out.add("Episodes");
            out.addAll(eps);
            if (found.size() > max) out.add(MORE + found.size() + " episodes");
        }
        if (!eps.isEmpty() && shows.size() > top) { out.add("More shows"); out.addAll(shows.subList(top, shows.size())); }
        if (q.length() > 2 && !q.equals(looked) && !Base.offline) out.add(LOOK);
        final boolean bare = adapter.items.size() == 1 && LOOK.equals(adapter.items.get(0));       // that row was only first for want of anything better
        boolean first = !q.equals(drawn) || bare || !results.hasFocus() && results.getFirstVisiblePosition() == 0 && results.getChildCount() > 0 && results.getChildAt(0).getTop() >= 0;      // a heading may have come in above
        drawn = q;
        adapter.set(out);
        // the list moves on to the first thing that can be chosen, which would push the heading off the top
        if (first) { if (!out.isEmpty() && out.get(0) instanceof String && out.size() > 1) results.setSelectionFromTop(1, Ui.dp(a, 38)); else results.setSelection(0); }
        if (first) results.post(() -> {                 // however high that heading turned out
            View h = results.getChildAt(0);
            if (h != null && results.getFirstVisiblePosition() == 0 && h.getTop() < results.getPaddingTop()) results.scrollListBy(h.getTop() - results.getPaddingTop());
        });
        final int n = shows.size(), m = found.size();
        if (first) { field.removeCallbacks(say); say = () -> field.announceForAccessibility(n + m == 0 ? "Nothing found" : Ui.count(n, "show") + (m > 0 ? ", " + Ui.count(m, "episode") : "")); field.postDelayed(say, 900); }
        results.setVisibility(out.isEmpty() ? View.GONE : View.VISIBLE);
        if (out.isEmpty() || out.size() == 1 && out.get(0).equals(LOOK)) {
            none = Ui.message(a, R.drawable.ic_search, "Nothing for \u201c" + q + "\u201d",
                    "Only allowed shows can be found here. Try another spelling, or part of the name.", null, null);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2);
            lp.topMargin = out.isEmpty() ? 0 : Ui.touch(a, 48);
            below.addView(none, lp);
        }
        if (q.equals(land) && !out.isEmpty()) { land = ""; results.post(() -> results.requestFocus()); }
    }

    private void forget(final String q) {
        a.lib.removeSearch(q);
        fillTiles();
        if (!field.isInTouchMode()) tileBox.requestFocus(View.FOCUS_DOWN);
        Ui.snack(a, "Removed \u201c" + q + "\u201d", "Undo", () -> { a.lib.addSearch(q); fillTiles(); });
    }

    /** 7 takes the highlighted recent search away. */
    @Override boolean key(int code) {
        View f = tileBox.findFocus();
        if (code != android.view.KeyEvent.KEYCODE_7 || f == null || !(f.getTag() instanceof String) || !((String) f.getTag()).startsWith("recent:")) return false;
        forget(((String) f.getTag()).substring(7));
        return true;
    }

    private void fillTiles() {
        String now = Store.version + "/" + a.lib.searches();
        if (now.equals(shown)) return;
        shown = now;
        tileBox.removeAllViews();
        List<String> recent = a.lib.searches();
        if (!recent.isEmpty()) {
            LinearLayout row = Shelf.strip(a, tileBox);
            for (final String q : recent) {
                View c = Ui.chip(a, q, false, v -> { look(q); });
                c.setTag("recent:" + q);
                c.setOnLongClickListener(v -> { forget(q); return true; });
                row.addView(c, Ui.margins(a, Ui.wrap(), 6, 2, 2, 8));
            }
            row.addView(Ui.iconButton(a, R.drawable.ic_delete, "Clear recent searches", 40, 20, Ui.SUBTLE, v -> {
                final List<String> was = a.lib.searches();
                a.lib.clearSearches();
                fillTiles();
                if (!field.isInTouchMode()) tileBox.requestFocus(View.FOCUS_DOWN);
                Ui.snack(a, "Recent searches cleared", "Undo", () -> { a.lib.setSearches(was); fillTiles(); });
            }));
        }
        final List<Object[]> cells = new ArrayList<>();
        List<Show> used = new ArrayList<>(a.store.popular(1));       // it's on the Popular tile
        for (Topics.Topic t : Topics.ALL) {
            List<Show> in = a.store.inTopic(t.id);
            if (in.isEmpty()) continue;
            Show face = in.get(0);
            for (Show s : in) if (!s.imageUrl.isEmpty() && !used.contains(s)) { face = s; break; }
            used.add(face);
            cells.add(new Object[]{t, face, in.size()});
        }
        final List<Show> all = a.store.shows();
        final List<Show> pop = a.store.popular(1);
        int cols = a.getResources().getConfiguration().screenWidthDp >= 600 ? 3 : 2;
        Shelf.grid(a, tileBox, cells.size() + 2, cols, 10, i -> {
            if (i == 0) return Shelf.topic(a, "Popular", Topics.POPULAR, pop.isEmpty() ? "" : pop.get(0).imageUrl, "Popular", a.store.popular(200).size(), v -> ShowListActivity.open(a, ShowListActivity.POPULAR));
            if (i == cells.size() + 1) return Shelf.topic(a, "All shows A\u2013Z", 0xFF3D4453, "", "\u05d0 A \u05d1 B", all.size(), v -> ShowListActivity.open(a, ShowListActivity.ALL));
            Object[] c = cells.get(i - 1);
            Topics.Topic t = (Topics.Topic) c[0];
            Show s = (Show) c[1];
            return Shelf.topic(a, t.name, t.color, s.imageUrl, s.name(), (Integer) c[2], v -> ShowListActivity.open(a, t.id));
        });
    }

    @Override void refresh() { if (field.getText().length() == 0) fillTiles(); else search(); }

    @Override void tick() { if (results.getVisibility() == View.VISIBLE) adapter.rebind(results); }

    @Override void scrollToTop() {
        if (tiles.isInTouchMode() && field.getText().length() == 0 && tiles.getScrollY() == 0) { focusSearch(); return; }        // pressed again: they want to search
        tiles.smoothScrollTo(0, 0); results.setSelection(0); }

    @Override void menu() { focusSearch(); }

    @Override boolean back() {
        if (field.getText().length() == 0) return false;
        field.setText("");
        field.removeCallbacks(search);
        search();
        if (!field.isInTouchMode()) tileBox.post(() -> tileBox.requestFocus(View.FOCUS_DOWN));      // not the search box, which would swallow the number keys
        return true;
    }
}
