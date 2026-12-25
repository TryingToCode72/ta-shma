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
        scroll = new ScrollView(a) {
            /** Keypad: rows scrolled to stay clear of the status bar. */
            @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect r) {
                r.top -= inset + (getScrollY() > 0 || r.top > 0 ? Ui.dp(a, 10) : 0);
                return super.computeScrollDeltaToGetChildRectOnScreen(r);
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        box = Ui.vertical(a);
        box.setPadding(0, 0, 0, Ui.dp(a, 20));
        scroll.addView(box);
        // the colour runs up behind the clock; once the page moves, the clock gets a plain background
        final android.widget.FrameLayout f = new android.widget.FrameLayout(a);
        f.addView(scroll, new android.widget.FrameLayout.LayoutParams(-1, -1));
        clock = new View(a);
        clock.setBackgroundColor(Ui.BG);
        clock.setAlpha(0);
        f.addView(clock, new android.widget.FrameLayout.LayoutParams(-1, 0));
        mist = new View(a);
        mist.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.BG, Ui.BG & 0xFFFFFF}));
        mist.setAlpha(0);
        f.addView(mist, new android.widget.FrameLayout.LayoutParams(-1, Ui.dp(a, Ui.compact(a) ? 10 : 16)));
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> { float on = Math.min(1f, y / (float) Ui.dp(a, 32)); clock.setAlpha(on); mist.setAlpha(on); });
        return f;
    }

    /** 7 clears the highlighted card: off Continue listening, or played for a new episode. */
    @Override boolean key(int code) {
        View f = box == null ? null : box.findFocus();
        if (code != android.view.KeyEvent.KEYCODE_7 || f == null || !(f.getTag() instanceof String) || !((String) f.getTag()).startsWith("ep:")) return false;
        String url = ((String) f.getTag()).substring(3);
        for (final Episode e : unfinished(a.store, a.lib, 10)) if (e.audioUrl.equals(url)) {
            if (Rows.isCurrent(e)) Ui.toast(a, "This one is in the player"); else Menus.drop(a, e, a::refresh);
            return true;
        }
        Object e = f.getTag(R.id.episode);
        if (e instanceof Episode) Menus.played(a, (Episode) e, true, a::refresh);
        return true;
    }

    private View clock, mist;
    private int inset;

    @Override void inset(int px) {
        inset = px;
        box.setPadding(0, px, 0, Ui.dp(a, 20));
        clock.getLayoutParams().height = px;
        clock.requestLayout();
        mist.setTranslationY(px);
    }

    @Override void scrollToTop() { scroll.smoothScrollTo(0, 0); }

    @Override void menu() {
        if (picking && doneButton != null) { welcomed(); return; }      // saves climbing back up on a keypad
        a.startActivity(new Intent(a, SettingsActivity.class));
    }

    private static String greeting() {
        Calendar c = Calendar.getInstance();
        int h = c.get(Calendar.HOUR_OF_DAY);
        if (c.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY && h >= 5) return "Good Shabbos";
        return h >= 5 && h < 12 ? "Good morning" : h >= 5 && h < 18 ? "Good afternoon" : "Good evening";
    }

    /** Started but not finished, most recent first. */
    static List<Episode> unfinished(Store store, Library lib, int max) {
        List<Episode> out = new ArrayList<>();
        Set<String> dropped = lib.dropped();
        for (Episode e : lib.history()) {
            if (dropped.contains(e.audioUrl) && !Rows.isCurrent(e)) continue;
            if (store.isAllowed(e.feedUrl) && !store.played(e.audioUrl) && (store.position(e.audioUrl) > 0 || Rows.isCurrent(e))) out.add(e);
            if (out.size() >= max) break;
        }
        // in shows that go in order, the one after the last finished takes its place
        for (Episode e : lib.nextUp()) {
            if (dropped.contains(e.audioUrl) || !store.isAllowed(e.feedUrl) || store.played(e.audioUrl) || store.position(e.audioUrl) > 0 || Rows.isCurrent(e)) continue;
            int at = 0;
            while (at < out.size() && out.get(at).heardAt > e.heardAt) at++;
            e.next = true;
            if (at < max) out.add(at, e);
        }
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    /** Until Home is left and opened again, a card stays where it is although its episode was started: the highlight is on it. */
    private String bar;
    private final Set<String> kept = new HashSet<>();

    private String inBar() {
        PlayerService p = PlayerService.get();
        Episode e = p != null && p.episode() != null ? p.episode() : MiniPlayer.last(a);
        return e == null ? "" : e.audioUrl;
    }

    @Override void arrive() {
        if (inBar().equals(bar)) return;
        bar = inBar();
        kept.clear();
        shown = "";
    }

    @Override void refresh() {
        PlayerService p = PlayerService.get();
        playing = p != null && p.episode() != null ? p.episode().audioUrl : "";
        // while picking shows on the first run the page stays put: following one only changes its tick
        String now = picking() ? "picking" + a.store.shows().size() + loading()
                : Store.version + "/" + Store.progressVersion + "/" + Library.version + "/" + loading() + "/" + places() + Base.offline + a.feeding + Luach.today() + "/" + aboutVersion + "/" + EpisodeIndex.version + "/" + greeting() + "/" + playing;
        if (now.equals(shown)) { badges(); done(); return; }
        shown = now;
        if (bar == null) bar = inBar();
        final Runnable back = fresh ? () -> scroll.post(() -> { scroll.scrollTo(0, 0); if (!box.isInTouchMode()) firstFocus().requestFocus(View.FOCUS_DOWN); }) : keep(scroll, box, a.getCurrentFocus() == null || !settled);
        final List<Integer> across = new ArrayList<>();
        for (View v : strips()) across.add(v.getScrollX());
        box.removeAllViews();
        plays.clear();
        fill();
        settled = !a.store.shows().isEmpty();
        scroll.post(() -> {
            List<View> now2 = strips();
            if (now2.size() == across.size()) for (int i = 0; i < across.size(); i++) now2.get(i).scrollTo(across.get(i), 0);
        });
        back.run();
        fresh = false;
    }

    private boolean fresh;         // a page they haven't seen yet: start at its top

    private boolean loading() { return a.syncing() && a.store.shows().isEmpty(); }

    /** Minutes into each unfinished episode, so the bars move on after listening. */
    private long places() {
        long n = 0;
        for (Episode e : unfinished(a.store, a.lib, 10)) n = n * 31 + a.store.position(e.audioUrl) / 60000;
        return n;
    }

    private String playing = "";
    private final List<android.widget.ImageView> plays = new ArrayList<>();
    private android.widget.TextView doneButton;

    private List<View> strips() {
        List<View> out = new ArrayList<>();
        for (int i = 0; i < box.getChildCount(); i++) if (box.getChildAt(i) instanceof android.widget.HorizontalScrollView) out.add(box.getChildAt(i));
        return out;
    }

    private void badges() {
        for (android.widget.ImageView v : plays) Shelf.speak(v);
    }

    /** First run, until Done is pressed (or, for someone updating, until they follow anything). */
    private boolean picking;

    private boolean picking() {
        if (!picking && !a.lib.welcomed() && a.store.myShows().isEmpty()) picking = true;
        return picking;
    }

    private void done() {
        if (doneButton == null) return;
        int n = a.store.myShows().size();
        doneButton.setText(Ui.withIcon(doneButton, R.drawable.ic_check, "Done \u00b7 " + n));
        doneButton.setContentDescription("Done, " + n + " followed");
        doneButton.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
        skip.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
    }

    private boolean settled;       // the first real screenful has been drawn
    private View first;

    @Override View firstFocus() {
        if (first != null && first.getParent() != null && !first.getFocusables(View.FOCUS_DOWN).isEmpty()) return first;
        for (int i = 1; i < box.getChildCount(); i++) if (!box.getChildAt(i).getFocusables(View.FOCUS_DOWN).isEmpty()) return box.getChildAt(i);
        return box;
    }

    @Override boolean ownMenu() { return picking; }

    @Override void tick() {
        if (scroll == null) return;
        PlayerService p = PlayerService.get();
        String now = p != null && p.episode() != null ? p.episode().audioUrl : "";
        if (now.equals(playing)) badges(); else refresh();
    }

    private void fill() {
        final Runnable changed = a::refresh;
        final Store store = a.store;
        final Library lib = a.lib;
        List<Show> mine = store.myShows();

        LinearLayout head = Ui.horizontal(a);
        head.setPadding(Ui.edge(a), Ui.dp(a, Ui.compact(a) ? 2 : 8), Ui.dp(a, 6), Ui.compact(a) ? 0 : Ui.dp(a, 4));
        head.addView(Ui.lines(Ui.heading(a, picking ? "Welcome" : greeting()), 1), Ui.weight(1));
        doneButton = null;
        if (picking) {                                         // one place for both, so the shows never move
            head.addView(skip = Ui.textButton(a, "Skip", v -> welcomed()));
            head.addView(doneButton = Ui.smallPrimary(a, R.drawable.ic_check, "Done", v -> welcomed()));
        }
        else head.addView(Ui.iconButton(a, R.drawable.ic_history, "Listening history", v -> EpisodeListActivity.open(a, EpisodeListActivity.HISTORY)));
        head.addView(Ui.iconButton(a, R.drawable.ic_settings, "Settings", v -> menu()));
        box.addView(head, Ui.matchWrap());

        if (store.shows().isEmpty()) {
            if (a.syncing()) box.addView(Rows.skeleton(a, 6, true));
            else box.addView(Ui.message(a, R.drawable.ic_cloud_off, "No shows yet", "Connect to the internet once to download your list of allowed shows.",
                    "Try again", v -> a.sync(true)));
            return;
        }
        if (picking) { welcome(changed); return; }

        final Set<String> fresh = new HashSet<>();
        List<Episode> latest = new ArrayList<>();
        Map<String, Integer> perShow = new HashMap<>();
        long week = System.currentTimeMillis() - 14L * 86400000;
        for (Episode e : lib.latest()) {
            if (!store.isMine(e.feedUrl) || !store.isAllowed(e.feedUrl) || store.played(e.audioUrl) || (store.position(e.audioUrl) > 0 || Rows.isCurrent(e)) && !kept.contains(e.audioUrl)) continue;
            String k = Store.key(e.feedUrl);
            if (e.pubMillis > System.currentTimeMillis() - 3L * 86400000) fresh.add(k);
            int n = perShow.containsKey(k) ? perShow.get(k) : 0;
            if (n < 2 && e.pubMillis > week && latest.size() < 12) { latest.add(e); perShow.put(k, n + 1); }
        }

        if (a.showing()) {                                    // seen now: no need to tell of these later
            List<Episode> rest = lib.untold();
            int had = rest.size();
            for (java.util.Iterator<Episode> it = rest.iterator(); it.hasNext(); ) { String u = it.next().audioUrl; for (Episode e : latest) if (e.audioUrl.equals(u)) { it.remove(); break; } }
            if (rest.size() < had) lib.setUntold(rest);
        }

        // a little of the current (or last) artwork's colour behind the greeting
        Episode face = resume0(store, lib);
        if (face != null && !face.art().isEmpty()) ImageLoader.load(a, face.art(), face.showTitle, new android.widget.ImageView(a), 120,
                (c, bmp) -> box.setBackground(Tint.header(c, 0.42f, Ui.dp(a, 240) + inset)));

        // shows listened to lately come first, then the rest
        final List<Show> quick = new ArrayList<>();
        for (Episode e : lib.history()) {
            Show s = store.find(e.feedUrl);
            if (s != null && store.isMine(s) && !quick.contains(s)) quick.add(s);
        }
        for (Show s : mine) if (!quick.contains(s)) quick.add(s);
        final java.util.Set<String> pins = a.lib.pinned();
        if (!pins.isEmpty()) java.util.Collections.sort(quick, (x, y) -> (pins.contains(x.key()) ? 0 : 1) - (pins.contains(y.key()) ? 0 : 1));
        int cols = Ui.tiny(a) || Ui.compact(a) && a.getResources().getConfiguration().fontScale >= 1.5f ? 1 : 2, max = Ui.compact(a) && a.getResources().getConfiguration().fontScale >= 1.5f ? 2 : Ui.tiny(a) ? 3 : Ui.compact(a) ? 4 : 6;
        first = Shelf.grid(a, box, Math.min(max, quick.size()), cols, 8, i -> Shelf.shortcut(a, quick.get(i), fresh.contains(quick.get(i).key()), changed));

        List<Episode> resume = unfinished(store, lib, 10);
        for (Episode e : latest) kept.add(e.audioUrl);
        for (java.util.Iterator<Episode> it = resume.iterator(); it.hasNext(); ) {                // the small screen has the one in the bar at the bottom already
            String u = it.next().audioUrl;
            if (Ui.compact(a) && u.equals(bar) || kept.contains(u)) it.remove();
        }
        saysOffline = false;
        if (Base.offline) {
            List<Episode> ready = new ArrayList<>();
            for (Episode e : lib.downloads()) if (store.isAllowed(e.feedUrl) && !store.played(e.audioUrl) && ready.size() < 12 && Downloads.state(a, e.audioUrl) == Downloads.DONE) ready.add(e);
            if (!ready.isEmpty()) {
                saysOffline = Ui.compact(a);              // no room to say it twice
                box.addView(Shelf.header(a, "Ready to play offline", null, v -> EpisodeListActivity.open(a, EpisodeListActivity.DOWNLOADS)), Shelf.gapAbove(a));
                plays.addAll(Shelf.wide(a, box, ready, changed));
            }
        }
        if (!resume.isEmpty()) {
            box.addView(Shelf.header(a, "Continue listening", null, resume.size() < 3 ? null : v -> EpisodeListActivity.open(a, EpisodeListActivity.STARTED)), Shelf.gapAbove(a));
            plays.addAll(Ui.compact(a) ? Shelf.wide(a, box, resume, changed) : Shelf.episodes(a, box, resume, changed));
        }
        if (!latest.isEmpty()) {
            box.addView(Shelf.header(a, "New episodes", null, v -> EpisodeListActivity.open(a, EpisodeListActivity.NEW)), Shelf.gapAbove(a));
            plays.addAll(Shelf.wide(a, box, latest, changed));
        } else if (a.feeding && !Base.offline) {                  // holds the place, so the page doesn't jump when they arrive
            box.addView(Shelf.header(a, "New episodes", null, null), Shelf.gapAbove(a));
            box.addView(Rows.skeleton(a, Ui.compact(a) ? 1 : 3, true));
        }

        today(changed);
        tries(quick, changed);

        // suggestions from the topics of the shows listened to most recently
        Set<String> usedTopics = new HashSet<>();
        Set<Show> used = new HashSet<>(mine);
        int made = 0;
        for (Show s : quick) {
            if (made >= 2) break;
            for (final String t : s.topics) {
                if (!usedTopics.add(t)) continue;
                List<Show> like = pick(made == 0 ? store.like(s, 30) : store.inTopic(t), used, 12);
                if (like.size() < 4) continue;
                final Topics.Topic topic = Topics.byId(t);
                box.addView(Shelf.header(a, topic.name, (made == 0 ? "More like " : "Because you follow ") + s.name(),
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

    boolean saysOffline;

    /** Episodes about this week's parsha or the Yom Tov coming up, from the feeds read so far. */
    private static List<Episode> about = new ArrayList<>();
    private static String aboutFor = "";
    private static long aboutDay;
    private static int aboutVersion;

    /** Today's daf, the parsha and the season: each looks for shiurim about it. */
    private void today(Runnable changed) {
        final long day = Luach.today();
        final String daf = Luach.daf(day), season = Luach.season(day);
        final String[] parsha = Luach.parsha(day, Luach.israel());
        final String week = android.text.TextUtils.join("\u2013", parsha);
        box.addView(Shelf.header(a, "Learn today", null, null), Shelf.gapAbove(a));
        List<Object[]> tiles = new ArrayList<>();
        tile(tiles, "Today's daf", daf, Topics.byId("daf").color, daf);
        if (parsha.length > 0) tile(tiles, "This week's parsha", week, Topics.byId("parsha").color, (parsha[0].length() < 5 ? "parsha " : "") + parsha[0].replaceAll("^Ki | Mos$", ""));
        if (season != null) tile(tiles, "Coming up", season, Topics.byId("yomtov").color, season.replace("Tisha B'Av", "Tisha"));
        Shelf.tiles(a, box, tiles);

        if (aboutDay != day) { about = new ArrayList<>(); aboutDay = day; }          // last week's parsha
        List<Episode> l = new ArrayList<>();
        for (Episode e : about) if (a.store.isAllowed(e.feedUrl) && !a.store.played(e.audioUrl)) l.add(e);
        if (l.size() >= 2) {
            box.addView(Shelf.header(a, season != null ? week.isEmpty() ? season : week + " & " + season : "Parshas " + week, null, null), Shelf.gapAbove(a));
            plays.addAll(Shelf.wide(a, box, l, changed));
        }
        final String now = day + "/" + EpisodeIndex.version;
        if (now.equals(aboutFor)) return;
        aboutFor = now;
        final android.content.Context app = a.getApplicationContext();
        Net.async(() -> {
            final List<String[]> names = new ArrayList<>();
            for (String p : parsha) names.add(Search.fold(p.replaceAll("^Ki | Mos$", "")).split(" "));
            if (season != null) names.add(Search.fold(season).split(" "));
            final Store st = new Store(app);
            List<Episode> out = new ArrayList<>();
            java.util.Map<String, Integer> from = new java.util.HashMap<>();              // a few voices, not one show's whole shelf
            for (Episode e : EpisodeIndex.pick(app, st, t -> { for (String[] n : names) if (Search.whole(t, n)) return true; return false; }, 60)) {
                Integer n = from.get(Store.key(e.feedUrl));
                if (n != null && n >= (st.isMine(e.feedUrl) ? 2 : 1) || out.size() == 10) continue;
                from.put(Store.key(e.feedUrl), n == null ? 1 : n + 1);
                out.add(e);
            }
            return out;
        }, (found, err) -> {
            if (found == null) return;
            boolean same = found.size() == about.size();
            for (int i = 0; same && i < found.size(); i++) same = found.get(i).audioUrl.equals(about.get(i).audioUrl);
            about = found;
            if (same) return;
            aboutVersion++;
            if (!a.isFinishing() && !picking) a.refresh();
        });
    }

    /** One recent episode each from shows like the ones listened to, new ones every day. */
    private static List<Episode> tries = new ArrayList<>();
    private static String triesFor = "";

    private void tries(List<Show> quick, Runnable changed) {
        List<Episode> l = new ArrayList<>();
        for (Episode e : tries) if (a.store.isAllowed(e.feedUrl) && !a.store.isMine(e.feedUrl) && !a.store.played(e.audioUrl) && !a.lib.notFor().contains(Store.key(e.feedUrl))) l.add(e);
        if (l.size() >= 3 && !Base.offline) {
            box.addView(Shelf.header(a, "Episodes to try", "From shows like yours", null), Shelf.gapAbove(a));
            plays.addAll(Shelf.wide(a, box, l, changed));
        }
        final android.content.Context app = a.getApplicationContext();
        final List<Show> near = new ArrayList<>(quick.subList(0, Math.min(4, quick.size())));
        final long day = System.currentTimeMillis() / 86400000L;
        final String now = day + "/" + Titles.written(app) + "/" + a.store.myShows().size();
        if (near.isEmpty() || now.equals(triesFor)) return;
        triesFor = now;
        Net.async(() -> {
            Store st = new Store(app);
            Set<String> not = new HashSet<>(), from = new HashSet<>();
            for (Show n : near) for (Show s : st.like(n, 10)) from.add(s.key());
            for (Show s : st.shows()) if (!from.contains(s.key())) not.add(s.key());
            final List<Episode> out = new ArrayList<>();
            final long since = System.currentTimeMillis() - 60L * 86400000;
            Titles.each(app, st, not, t -> true, 1, e -> { if (e.pubMillis > since && !st.played(e.audioUrl) && st.position(e.audioUrl) <= 0) out.add(e); });
            Collections.shuffle(out, new java.util.Random(day));
            return out.size() > 9 ? new ArrayList<>(out.subList(0, 9)) : out;
        }, (found, err) -> {
            if (found == null || found.isEmpty()) return;
            tries = found;
            aboutVersion++;
            if (!a.isFinishing() && !picking) a.refresh();
        });
    }

    private void tile(List<Object[]> l, String over, String name, int color, String query) {
        l.add(new Object[]{over, name, color, (View.OnClickListener) v -> a.look(query)});
    }

    private static Episode resume0(Store store, Library lib) {
        for (Episode e : lib.history()) if (store.isAllowed(e.feedUrl)) return e;
        return null;
    }

    /** Takes shows not used yet; the order shifts a little each day so Home isn't always the same. */
    private List<Show> pick(List<Show> from, Set<Show> used, int max) {
        List<Show> pool = new ArrayList<>();
        Set<String> no = a.lib.notFor();
        for (Show s : from) if (!used.contains(s) && !no.contains(s.key()) && !s.imageUrl.isEmpty()) pool.add(s);
        if (pool.size() > 40) pool = new ArrayList<>(pool.subList(0, 40));
        Collections.shuffle(pool, new java.util.Random(System.currentTimeMillis() / 86400000L));
        List<Show> out = new ArrayList<>(pool.subList(0, Math.min(max, pool.size())));
        used.addAll(out);
        return out;
    }

    private View skip;

    private void welcomed() {
        a.lib.setWelcomed();
        picking = false;
        doneButton = null;
        fresh = true;
        a.askNotifications();
        a.refresh();
        a.checkFeeds();
    }

    private View restore;

    /** First run: pick shows to follow. */
    private void welcome(final Runnable changed) {
        android.widget.TextView t = Ui.text(a, Ui.compact(a) && Ui.keypad(a) ? "Choose shows to follow with OK. Menu finishes." : "Choose a few shows to follow. Their new episodes will show up here.", 15, Ui.SUBTLE, Ui.REGULAR);
        t.setLineSpacing(0, 1.2f);
        t.setPadding(Ui.edge(a), 0, Ui.edge(a), Ui.dp(a, 6));
        box.addView(t);
        done();
        restore = Ui.textButton(a, "I have a backup file from another phone", v -> a.startActivity(new Intent(a, SettingsActivity.class).putExtra("restore", true)));
        LinearLayout chips = Shelf.strip(a, box);
        chips.addView(Ui.chip(a, "Search all shows", true, v -> ShowListActivity.pick(a, ShowListActivity.ALL)), Ui.margins(a, Ui.wrap(), 6, 4, 2, 8));
        for (final Topics.Topic tp : Topics.ALL) {
            if (a.store.inTopic(tp.id).isEmpty()) continue;
            chips.addView(Ui.chip(a, tp.name, false, v -> ShowListActivity.pick(a, tp.id)), Ui.margins(a, Ui.wrap(), 6, 4, 2, 8));
        }
        box.addView(Shelf.header(a, "Popular on Ta Shma", null, v -> ShowListActivity.pick(a, ShowListActivity.POPULAR)));
        for (final Show s : a.store.popular(20)) {
            final View[] r = new View[1];
            r[0] = Rows.show(a, null, s, null, v -> ((Rows.Holder) r[0].getTag()).more.performClick(), changed);     // here OK or a tap chooses
            box.addView(r[0]);
            if (first == null || first.getParent() == null) first = r[0];
        }
        box.addView(restore, Ui.margins(a, Ui.matchWrap(), 8, 8, 8, 0));
        box.addView(Ui.textButton(a, "I'm coming from Pocket Casts", v -> a.startActivity(new Intent(a, ImportActivity.class))), Ui.margins(a, Ui.matchWrap(), 8, 0, 8, 0));
    }
}
