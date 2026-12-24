package app.kosherpods;

import android.content.Intent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Shortcuts, Continue listening, new episodes and suggestions. */
final class HomeTab extends MainActivity.Tab {
    private LinearLayout box;
    private ScrollView scroll;
    private String shown = "";

    HomeTab(MainActivity a) { super(a); }

    @Override View build() {
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        box = Ui.vertical(a);
        box.setPadding(0, 0, 0, Ui.dp(a, 20));
        scroll.addView(box);
        return scroll;
    }

    @Override void scrollToTop() { scroll.smoothScrollTo(0, 0); }

    @Override void menu() { a.startActivity(new Intent(a, SettingsActivity.class)); }

    private static String greeting() {
        Calendar c = Calendar.getInstance();
        int h = c.get(Calendar.HOUR_OF_DAY);
        if (c.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY && h >= 5) return "Good Shabbos";
        return h < 5 ? "Good night" : h < 12 ? "Good morning" : h < 18 ? "Good afternoon" : "Good evening";
    }

    /** Started but not finished, most recent first. */
    static List<Episode> unfinished(Store store, Library lib, int max) {
        List<Episode> out = new ArrayList<>();
        for (Episode e : lib.history()) {
            if (store.isAllowed(e.feedUrl) && !store.played(e.audioUrl) && store.position(e.audioUrl) > 0 && !Rows.isCurrent(e)) out.add(e);
            if (out.size() >= max) break;
        }
        return out;
    }

    @Override void refresh() {
        PlayerService p = PlayerService.get();
        String now = Store.version + "/" + Library.version + "/" + a.syncing() + "/" + greeting()
                + "/" + (p != null && p.episode() != null ? p.episode().audioUrl + p.isPlaying() : "");
        if (now.equals(shown)) return;
        shown = now;
        // remember where the keypad focus and scroll were
        View f = box.findFocus();
        final CharSequence focused = f == null ? null : f.getContentDescription();
        final boolean take = f != null || a.getCurrentFocus() == null || !settled;
        final int y = scroll.getScrollY();
        box.removeAllViews();
        fill();
        settled = !a.store.shows().isEmpty();
        scroll.post(() -> {
            if (take) refocus(box, focused);
            scroll.scrollTo(0, y);
        });
    }

    private boolean settled;       // the first real screenful has been drawn
    private View first;

    @Override View firstFocus() { return first != null && first.getParent() != null ? first : box; }

    @Override void tick() { if (scroll != null) refresh(); }

    private void fill() {
        final Runnable changed = a::refresh;
        final Store store = a.store;
        final Library lib = a.lib;
        List<Show> mine = store.myShows();

        LinearLayout head = Ui.horizontal(a);
        head.setPadding(Ui.edge(a), Ui.dp(a, Ui.compact(a) ? 2 : 8), Ui.dp(a, 6), Ui.dp(a, 4));
        head.addView(Ui.lines(Ui.heading(a, mine.isEmpty() ? "Welcome" : greeting()), 1), Ui.weight(1));
        head.addView(Ui.iconButton(a, R.drawable.ic_history, "Listening history", v -> EpisodeListActivity.open(a, EpisodeListActivity.HISTORY)));
        head.addView(Ui.iconButton(a, R.drawable.ic_settings, "Settings", v -> menu()));
        box.addView(head, Ui.matchWrap());

        if (store.shows().isEmpty()) {
            if (a.syncing()) box.addView(Rows.skeleton(a, 6, true));
            else box.addView(Ui.message(a, R.drawable.ic_cloud_off, "No shows yet", "Connect to the internet once to download your list of allowed shows.",
                    "Try again", v -> a.sync(true)));
            return;
        }
        if (mine.isEmpty()) { welcome(changed); return; }

        final Set<String> fresh = new HashSet<>();
        List<Episode> latest = new ArrayList<>();
        Map<String, Integer> perShow = new HashMap<>();
        long week = System.currentTimeMillis() - 14L * 86400000;
        for (Episode e : lib.latest()) {
            if (!store.isMine(e.feedUrl) || !store.isAllowed(e.feedUrl) || store.played(e.audioUrl) || store.position(e.audioUrl) > 0) continue;
            String k = Store.key(e.feedUrl);
            if (e.pubMillis > System.currentTimeMillis() - 3L * 86400000) fresh.add(k);
            int n = perShow.containsKey(k) ? perShow.get(k) : 0;
            if (n < 2 && e.pubMillis > week && latest.size() < 12) { latest.add(e); perShow.put(k, n + 1); }
        }

        // shows listened to lately come first, then the rest
        final List<Show> quick = new ArrayList<>();
        for (Episode e : lib.history()) {
            Show s = store.find(e.feedUrl);
            if (s != null && store.isMine(s) && !quick.contains(s)) quick.add(s);
        }
        for (Show s : mine) if (!quick.contains(s)) quick.add(s);
        int cols = 2, max = Ui.compact(a) ? 4 : 6;
        first = Shelf.grid(a, box, Math.min(max, quick.size()), cols, 8, i -> Shelf.shortcut(a, quick.get(i), fresh.contains(quick.get(i).key()), changed));

        List<Episode> resume = unfinished(store, lib, 10);
        if (!resume.isEmpty()) {
            box.addView(Shelf.header(a, "Continue listening", null, null), Shelf.gapAbove(a));
            Shelf.episodes(a, box, resume, changed);
        }
        if (!latest.isEmpty()) {
            box.addView(Shelf.header(a, "New episodes", null, v -> EpisodeListActivity.open(a, EpisodeListActivity.NEW)), Shelf.gapAbove(a));
            Shelf.episodes(a, box, latest, changed);
        }

        // suggestions from the topics of the shows listened to most recently
        Set<String> usedTopics = new HashSet<>();
        Set<Show> used = new HashSet<>(mine);
        int made = 0;
        for (Show s : quick) {
            if (made >= 2) break;
            for (final String t : s.topics) {
                if (!usedTopics.add(t)) continue;
                List<Show> like = pick(store.inTopic(t), used, 12);
                if (like.size() < 4) continue;
                final Topics.Topic topic = Topics.byId(t);
                box.addView(Shelf.header(a, made == 0 ? "More like " + s.name() : topic.name, made == 0 ? topic.name : "Because you follow " + s.name(),
                        v -> ShowListActivity.open(a, t)), Shelf.gapAbove(a));
                Shelf.shows(a, box, like, changed);
                made++;
                break;
            }
        }
        List<Show> top = pick(store.popular(80), used, 12);
        if (!top.isEmpty()) {
            box.addView(Shelf.header(a, "Popular on Ta Shma", null, v -> ShowListActivity.open(a, ShowListActivity.POPULAR)), Shelf.gapAbove(a));
            Shelf.shows(a, box, top, changed);
        }
    }

    /** Takes shows not used yet; the order shifts a little each day so Home isn't always the same. */
    private static List<Show> pick(List<Show> from, Set<Show> used, int max) {
        List<Show> pool = new ArrayList<>();
        for (Show s : from) if (!used.contains(s) && !s.imageUrl.isEmpty()) pool.add(s);
        if (pool.size() > 40) pool = new ArrayList<>(pool.subList(0, 40));
        Collections.shuffle(pool, new java.util.Random(System.currentTimeMillis() / 86400000L));
        List<Show> out = new ArrayList<>(pool.subList(0, Math.min(max, pool.size())));
        used.addAll(out);
        return out;
    }

    /** First run: pick shows to follow. */
    private void welcome(final Runnable changed) {
        android.widget.TextView t = Ui.text(a, "Follow a few shows and their new episodes will show up here.", 15, Ui.SUBTLE, Ui.REGULAR);
        t.setLineSpacing(0, 1.2f);
        t.setPadding(Ui.edge(a), 0, Ui.edge(a), Ui.dp(a, 6));
        box.addView(t);
        LinearLayout chips = Shelf.strip(a, box);
        for (int i = 0; i < 9; i++) {
            final Topics.Topic tp = Topics.ALL.get(i);
            chips.addView(Ui.chip(a, tp.name, false, v -> ShowListActivity.open(a, tp.id)), Ui.margins(a, Ui.wrap(), 6, 4, 2, 8));
        }
        box.addView(Shelf.header(a, "Popular on Ta Shma", null, v -> ShowListActivity.open(a, ShowListActivity.POPULAR)));
        for (final Show s : a.store.popular(20)) box.addView(Rows.show(a, null, s, null, v -> Rows.open(a, s), changed));
    }
}
