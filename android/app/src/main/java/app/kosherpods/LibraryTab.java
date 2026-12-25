package app.kosherpods;

import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Followed shows plus Saved, Downloads, New episodes and History. */
final class LibraryTab extends MainActivity.Tab {
    private static final String[] SORTS = {"Recent episode", "Recently played", "A\u2013Z"};
    private LinearLayout box;
    private ScrollView scroll;
    private String shown = "";
    private View first;

    @Override View firstFocus() { return first != null ? first : box; }

    LibraryTab(MainActivity a) { super(a); }

    @Override View build() {
        scroll = new Ui.Page(a);
        box = Ui.vertical(a);
        box.setPadding(0, 0, 0, Ui.dp(a, 20));
        scroll.addView(box);
        return scroll;
    }

    @Override void scrollToTop() { scroll.smoothScrollTo(0, 0); }

    @Override void menu() { sort(); }

    @Override void refresh() {
        String now = Store.version + "/" + Store.progressVersion + "/" + Library.version + "/" + a.lib.librarySort() + a.lib.libraryGrid() + "/" + a.lib.listening(1)[0] / 60;
        if (now.equals(shown)) return;
        shown = now;
        final Runnable back = keep(scroll, box, false);
        box.removeAllViews();
        fill();
        back.run();
    }

    private void sort() {
        Sheet s = new Sheet(a).title("Sort shows by");
        for (int i = 0; i < SORTS.length; i++) {
            final int n = i;
            s.row(0, SORTS[i], null, a.lib.librarySort() == i, () -> { a.lib.setLibrarySort(n); refresh(); });
        }
        s.show();
    }

    private int allowed(List<Episode> l) {
        int n = 0;
        for (Episode e : l) if (a.store.isAllowed(e.feedUrl)) n++;
        return n;
    }

    /** Unplayed ones from the last month. */
    private int fresh() {
        int n = 0;
        for (Episode e : a.lib.latest()) if (a.store.isMine(e.feedUrl) && a.store.isAllowed(e.feedUrl) && !a.store.played(e.audioUrl)) n++;
        return n;
    }

    private void fill() {
        final Library lib = a.lib;
        final Store store = a.store;
        LinearLayout head = Ui.horizontal(a);
        head.setPadding(Ui.edge(a), Ui.dp(a, Ui.compact(a) ? 2 : 8), Ui.dp(a, 6), Ui.dp(a, 4));
        head.addView(Ui.lines(Ui.heading(a, "Library"), 1), Ui.weight(1));
        head.addView(Ui.iconButton(a, R.drawable.ic_add, "Add a show", v -> Ui.withPin(a, () -> AddShowActivity.open(a))));
        head.addView(Ui.iconButton(a, R.drawable.ic_settings, "Settings", v -> a.startActivity(new android.content.Intent(a, SettingsActivity.class))));
        box.addView(head, Ui.matchWrap());

        final int[] icons = {R.drawable.ic_favorite_fill, R.drawable.ic_download_done_fill, R.drawable.ic_playlist_play, R.drawable.ic_podcasts, R.drawable.ic_library_music, R.drawable.ic_history};
        final int[] colors = {0xFF8E3B5E, 0xFF2B7A5B, QueueActivity.COLOR, 0xFFA8641A, PlaylistsActivity.COLOR, 0xFF3F4FA3};
        final String[] names = {"Saved", "Downloads", "Up Next", "New episodes", "Playlists", "History"};
        final int[] counts = {allowed(lib.saved()), allowed(lib.downloads()), allowed(lib.queue()), fresh(), lib.playlists().size(), allowed(lib.history())};
        first = Shelf.grid(a, box, 6, 2, 8, i -> {
            final String n = i == 4 ? Ui.count(counts[i], "playlist") : i == 3 ? counts[i] + " unplayed" : Ui.count(counts[i], "episode");
            LinearLayout c = Ui.horizontal(a);
            c.setBackground(Ui.round(a, Ui.CARD, 10));
            boolean tiny = Ui.tiny(a);
            c.setPadding(Ui.dp(a, tiny ? 8 : 10), Ui.dp(a, Ui.compact(a) ? 5 : 9), Ui.dp(a, tiny ? 4 : 10), Ui.dp(a, Ui.compact(a) ? 5 : 9));
            c.setMinimumHeight(Ui.touch(a, 44));
            ImageView ic = Ui.icon(a, icons[i], tiny ? 28 : 34, 0xFFFFFFFF);
            int p = Ui.dp(a, tiny ? 5 : 8);
            ic.setPadding(p, p, p, p);
            ic.setBackground(Ui.round(a, colors[i], 8));
            c.addView(ic);
            LinearLayout t = Ui.vertical(a);
            t.addView(Ui.lines(Ui.text(a, tiny && i == 3 ? "New" : names[i], tiny ? 12 : 14, Ui.TEXT, Ui.BOLD), 1));
            t.addView(Ui.lines(Ui.text(a, counts[i] == 0 ? i == 3 ? "All caught up" : i == 4 ? "Make your own" : "Empty" : n, 12, Ui.SUBTLE, Ui.REGULAR), 1), Ui.margins(a, Ui.matchWrap(), 0, 2, 0, 0));
            c.addView(t, Ui.margins(a, Ui.weight(1), tiny ? 7 : 10, 0, 0, 0));
            c.setContentDescription(names[i] + ", " + n);
            return Ui.asButton(Ui.tap(c, 10, v -> {
                if (i == 2) a.startActivity(new android.content.Intent(a, QueueActivity.class));
                else if (i == 4) a.startActivity(new android.content.Intent(a, PlaylistsActivity.class));
                else EpisodeListActivity.open(a, i == 0 ? EpisodeListActivity.SAVED : i == 1 ? EpisodeListActivity.DOWNLOADS : i == 3 ? EpisodeListActivity.NEW : EpisodeListActivity.HISTORY);
            }));
        });

        final List<Show> mine = store.myShows();
        if (mine.isEmpty()) {
            box.addView(Ui.message(a, R.drawable.ic_podcasts, "No shows yet", "Shows you follow are kept here.", "Find shows", v -> a.goTab(NavBar.BROWSE, false)));
            week();
            return;
        }
        final Map<String, Long> newest = new HashMap<>(), played = new HashMap<>();
        for (Episode e : lib.latest()) { String k = Store.key(e.feedUrl); if (!newest.containsKey(k)) newest.put(k, e.pubMillis); }
        long rank = 1_000_000;
        for (Episode e : lib.history()) { String k = Store.key(e.feedUrl); if (!played.containsKey(k)) played.put(k, rank--); }
        final int sort = lib.librarySort();
        if (sort < 2) {
            final Map<String, Long> by = sort == 0 ? newest : played;
            Collections.sort(mine, (x, y) -> Long.compare(by.containsKey(y.key()) ? by.get(y.key()) : 0, by.containsKey(x.key()) ? by.get(x.key()) : 0));
        }

        final java.util.Set<String> pins = lib.pinned();
        if (!pins.isEmpty()) Collections.sort(mine, (x, y) -> (pins.contains(x.key()) ? 0 : 1) - (pins.contains(y.key()) ? 0 : 1));

        LinearLayout tools = Ui.horizontal(a);
        tools.setPadding(Ui.edge(a) - Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 6), 0);
        LinearLayout sb = Ui.horizontal(a);
        sb.setMinimumHeight(Ui.touch(a, Ui.compact(a) ? 44 : 48));
        sb.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 12), 0);
        sb.addView(Ui.icon(a, R.drawable.ic_sort, 20, Ui.TEXT));
        sb.addView(Ui.text(a, SORTS[sort], 14, Ui.TEXT, Ui.MEDIUM), Ui.margins(a, Ui.wrap(), 8, 0, 0, 0));
        sb.setTag("sort");
        sb.setContentDescription("Sorted by " + SORTS[sort]);
        tools.addView(Ui.asButton(Ui.tap(sb, 20, v -> sort())));
        tools.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));
        if (mine.size() > 5) {
            View find = Ui.iconButton(a, R.drawable.ic_search, "Search your shows", 44, 22, Ui.TEXT, v -> ShowListActivity.mine(a));
            find.setTag("find");
            tools.addView(find);
        }
        final boolean grid = lib.libraryGrid();
        View look = Ui.iconButton(a, grid ? R.drawable.ic_format_list_bulleted : R.drawable.ic_grid_view, grid ? "Show as list" : "Show as grid", 44, 22, Ui.TEXT,
                v -> { lib.setLibraryGrid(!grid); refresh(); });
        look.setTag("look");
        tools.addView(look);
        box.addView(tools, Ui.matchWrap());

        if (grid) {
            final int cols = a.getResources().getConfiguration().screenWidthDp >= 600 ? 5 : 3;
            // artwork lines up with the page margin; the cells reach a little past it for the focus ring
            final int gap = Ui.dp(a, 12), size = (a.getResources().getDisplayMetrics().widthPixels - 2 * Ui.edge(a) - gap * (cols - 1)) / cols;
            View g = Shelf.grid(a, box, mine.size(), cols, 4, i -> {
                final Show s = mine.get(i);
                LinearLayout c = Ui.vertical(a);
                int p = Ui.dp(a, 4);
                c.setPadding(p, p, p, p);
                ImageView art = Ui.art(a, 90, 8);
                ImageLoader.load(a, s.imageUrl, s.name(), art, size);
                c.addView(art, new LinearLayout.LayoutParams(size, size));
                c.addView(Ui.lines(Ui.text(a, s.name(), 13, Ui.TEXT, Ui.MEDIUM), 2), Ui.margins(a, Ui.matchWrap(), 0, 6, 0, 0));
                c.setContentDescription(s.name());
                c.setOnLongClickListener(v -> { Menus.show(a, s, a::refresh); return true; });
                c.setTag("show:" + s.key());
                return Ui.asButton(Ui.tap(c, 10, v -> Rows.open(a, s)));
            });
            int side = Ui.edge(a) - Ui.dp(a, 6);
            g.setPadding(side, 0, side, 0);
        } else for (final Show s : mine) {
            Long t = newest.get(s.key());
            String by = Rows.host(s);
            String d = t == null || t <= 0 ? "" : Ui.day(a, t);
            if (pins.contains(s.key())) d = d.isEmpty() ? "Pinned" : "Pinned \u00b7 " + d;
            View r = Rows.show(a, null, s, d.isEmpty() ? by : by.isEmpty() ? d : d + " \u00b7 " + by, v -> Rows.open(a, s), a::refresh);
            ImageView more = ((Rows.Holder) r.getTag()).more;      // everything here is followed: a tick would say nothing
            Ui.setIcon(more, R.drawable.ic_more_vert, Ui.SUBTLE, "More options for " + s.name());
            more.setOnClickListener(v -> Menus.show(a, s, a::refresh));
            box.addView(r);
        }
        week();
    }

    private void week() {
        View card = StatsActivity.week(a, a.lib);
        if (card == null) return;
        Ui.asButton(Ui.tap(card, 10, v -> a.startActivity(new android.content.Intent(a, StatsActivity.class))));
        box.addView(card, Ui.margins(a, Ui.matchWrap(), 16, 18, 16, 0));
    }
}
