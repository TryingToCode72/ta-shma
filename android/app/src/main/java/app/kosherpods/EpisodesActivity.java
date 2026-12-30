package app.kosherpods;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Show page: artwork, follow, play, filters and every episode. */
public class EpisodesActivity extends Base {
    private static final String[] FILTERS = {"All", "Unplayed", "Started", "Downloaded"}, BRIEF = {"All", "New", "Started", "Downloaded"};
    private Show show;
    private final List<Episode> all = new ArrayList<>();
    private String about = "";
    private int filter, season;
    private TextView seasonChip;
    private String query = "";
    private ListView list;
    private Rows.Adapter<Episode> adapter;
    private View backdrop;
    private final List<View> top3 = new ArrayList<>();      // hidden while searching, to make room for results
    private LinearLayout page, header, bar, state;
    private final android.graphics.drawable.ColorDrawable barTint = new android.graphics.drawable.ColorDrawable(Ui.BG);
    private float barShown;
    private View barFade;
    private ImageView follow2;
    private ImageView art;
    private TextView title, author, facts, blurb, barTitle, follow, play;
    private final TextView[] chips = new TextView[FILTERS.length];
    private EditText find;
    private FrameLayout findBox;
    private int color = Ui.CARD_HI, top;
    private boolean loading, tried;
    private LinearLayout tools;

    @Override protected boolean saysOffline() { return all.isEmpty() && tried && !loading; }

    @Override protected View home() {
        if (adapter != null && atTop) { atTop = false; toTop(play); return null; }
        return adapter == null ? null : list.getFirstVisiblePosition() == 0 && header.getTop() + play.getHeight() > 0 && play.isShown() ? play : firstIn(list);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        show = store.find(getIntent().getStringExtra("feed"));
        if (show == null) { // not on the allowlist: refuse
            android.widget.Toast.makeText(this, "That show is not on your allowed list.", android.widget.Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        about = tidy(show.about);
        filter = b != null ? b.getInt("filter") : lib.hidePlayed() ? 1 : 0;
        FrameLayout stack = new FrameLayout(this);
        page = Ui.vertical(this);
        list = Rows.list(this);
        list.setVerticalFadingEdgeEnabled(false);          // the bar above it has a fade of its own
        list.addHeaderView(header(), null, false);
        adapter = new Rows.Adapter<Episode>() {
            @Override View row(View convert, Episode e, int pos) { return Rows.episode(EpisodesActivity.this, convert, e, false, null, () -> apply()); }
            @Override String id(Episode e) { return e.audioUrl; }
        };
        list.addFooterView(more = Ui.vertical(this), null, false);
        list.setAdapter(adapter);
        backdrop = new View(this);                 // the colour behind the header; moves with it
        stack.addView(backdrop, new FrameLayout.LayoutParams(-1, Ui.dp(this, 460)));
        stack.addView(list, new FrameLayout.LayoutParams(-1, -1));

        // collapsing bar: the show's name fades in once the header scrolls away
        FrameLayout barBox = new FrameLayout(this);
        LinearLayout barAll = Ui.vertical(this);
        barFade = new View(this);                  // rows dissolve under the bar instead of meeting an edge
        barFade.setAlpha(0f);
        barAll.addView(barBox, Ui.matchWrap());
        barAll.addView(barFade, new LinearLayout.LayoutParams(-1, Ui.dp(this, 10)));
        barBox.setBackground(barTint);
        barTint.setAlpha(0);
        follow2 = Ui.iconButton(this, R.drawable.ic_search, "Search this show", v -> openFind());
        bar = topBar(show.name(), follow2, Ui.iconButton(this, R.drawable.ic_more_vert, "More options", v -> menu()));
        barTitle = (TextView) bar.getChildAt(1);
        barTitle.setAlpha(0f);
        barBox.addView(bar, new FrameLayout.LayoutParams(-1, -2));
        stack.addView(barAll, new FrameLayout.LayoutParams(-1, -2));
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { }
            @Override public void onScroll(AbsListView v, int first, int visible, int total) {
                backdrop.setTranslationY(first > 0 || header.getHeight() == 0 ? (first > 0 ? -backdrop.getHeight() : 0) : header.getTop() - list.getPaddingTop());
                float gone = first > 0 || findBox.getVisibility() == View.VISIBLE ? 1f : header.getHeight() == 0 ? 0f : Math.min(1f, Math.max(0f, (list.getPaddingTop() - header.getTop() - title.getTop()) / (float) Ui.dp(EpisodesActivity.this, 50)));
                barShown = gone;
                if (list.isInTouchMode()) atTop = first == 0 && gone < 0.5f;
                barTint.setAlpha((int) (255 * gone));
                barTitle.setAlpha(gone);
                View on = list.isInTouchMode() ? null : list.getFocusedChild();
                barFade.setAlpha(on != null && on.getTop() < list.getPaddingTop() + barFade.getHeight() ? 0f : gone);         // not over the row the keypad has just chosen
            }
        });
        frame(stack, true, !Ui.compact(this));
        tint(show.imageUrl.isEmpty() ? Tint.fromName(show.name()) : Ui.CARD_HI);
        ImageLoader.load(this, show.imageUrl, show.name(), art, art.getLayoutParams().width, (c, bmp) -> tint(c));
        updateHeader();
        if (b != null) {
            if (b.getInt("season") > 0) pickSeason(b.getInt("season"));
            if (!b.getString("query", "").isEmpty()) { openFind(); find.setText(b.getString("query")); }
        }
        load();
        focusPlay();
    }

    /** ListView takes the first focus itself, which shows no ring: hand it to the Play button. */
    private void focusPlay() {
        list.post(() -> { View f = getCurrentFocus(); if (!list.isInTouchMode() && (f == null || f == list)) play.requestFocus(); });
    }

    @Override protected void topInset(int px) {
        top = px;
        ((View) bar.getParent()).setPadding(0, 0, 0, 0);
        bar.setPadding(bar.getPaddingLeft(), px + Ui.dp(this, 2), bar.getPaddingRight(), Ui.dp(this, 2));
        // the list starts below the bar, so moving up with the keypad never leaves the chosen row underneath it
        list.setPadding(0, px + Ui.dp(this, Ui.compact(this) ? 50 : 54), 0, Ui.dp(this, 16));
        header.setPadding(0, 0, 0, Ui.dp(this, 4));
    }

    private void tint(int c) {
        color = c;
        backdrop.setBackground(Tint.wash(c, 0.85f));
        int in = Ui.mix(Ui.BG, c, 0.5f);
        barTint.setColor(in);
        barFade.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{in, in & 0xFFFFFF}));
        barTint.setAlpha((int) (255 * barShown));
    }

    private boolean brief;              // little room for the names of the filters

    private View header() {
        boolean small = Ui.compact(this);
        header = Ui.vertical(this);
        LinearLayout row = Ui.horizontal(this);
        row.setPadding(Ui.edge(this), Ui.tiny(this) ? Ui.dp(this, 9) : 0, Ui.edge(this), 0);
        art = Ui.art(this, small ? 78 : 128, 8);
        row.addView(art);
        LinearLayout t = Ui.vertical(this);
        title = Ui.lines(Ui.text(this, show.name(), small ? 22 : 24, Ui.TEXT, Ui.BOLD), 2);
        // very large words must leave room for an episode
        float big = getResources().getConfiguration().fontScale, less = small && big > 1.3f ? 1.3f / big : 1f;
        Ui.fit(title, (small ? 22 : 24) * less, (small ? 17 : 20) * less, 3);
        author = Ui.lines(Ui.text(this, "", 14, 0xFFE4E7ED, Ui.MEDIUM), !small && big > 1.3f ? 2 : 1);
        brief = small || big >= 1.25f;
        facts = Ui.lines(Ui.text(this, "", 13, 0xFFD0D4DD, Ui.REGULAR), 1);
        if (small) { Ui.cap(author, 1.3f); Ui.cap(facts, 1.3f); }
        t.addView(title);
        t.addView(author, Ui.margins(this, Ui.matchWrap(), 0, 6, 0, 0));
        t.addView(facts, Ui.margins(this, Ui.matchWrap(), 0, 4, 0, 0));
        row.addView(t, Ui.margins(this, Ui.weight(1), 14, 0, 0, 0));
        header.addView(row, Ui.matchWrap());
        top3.add(row);

        LinearLayout buttons = Ui.horizontal(this);
        play = Ui.primary(this, "Play", v -> playBest());
        follow = Ui.button(this, "Follow", v -> Rows.toggleFollow(this, show, () -> { updateHeader(); }));
        if (small) { Ui.cap(follow, 1.3f); Ui.cap(play, 1.3f); }
        buttons.addView(play, Ui.weight(1));
        buttons.addView(follow, Ui.margins(this, Ui.wrap(), 8, 0, 0, 0));
        header.addView(buttons, Ui.margins(this, Ui.matchWrap(), small ? 14 : 16, Ui.tiny(this) ? 12 : small ? 9 : 16, small ? 14 : 16, 0));
        top3.add(buttons);

        blurb = Ui.lines(Ui.text(this, "", 14, 0xFFD5D9E2, Ui.REGULAR), small ? 1 : 3);
        blurb.setPadding(Ui.edge(this) - Ui.dp(this, 8), Ui.dp(this, small ? 6 : 8), Ui.edge(this) - Ui.dp(this, 8), Ui.dp(this, small ? 6 : 8));
        if (small) { play.setTextSize(Ui.size(this, 15)); Ui.cap(play, 1.3f); }
        play.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        Ui.tap(blurb, 8, v -> about());
        header.addView(blurb, Ui.margins(this, Ui.matchWrap(), 8, 6, 8, 0));

        find = Ui.field(this, "Search this show");
        findBox = Ui.searchBox(this, find);
        findBox.setVisibility(View.GONE);
        find.setOnEditorActionListener((v, id, e) -> { hideKeyboard(); toFirstRow(); return true; });
        find.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { query = s.toString().trim(); find.removeCallbacks(search); find.postDelayed(search, 180); }
            @Override public void afterTextChanged(android.text.Editable e) { }
        });
        header.addView(findBox, Ui.margins(this, Ui.matchWrap(), 16, Ui.tiny(this) ? 18 : 6, 16, 4));          // there the title bar reaches further down

        tools = Ui.horizontal(this);          // the sort button stays put at the right while the chips scroll
        header.addView(tools, Ui.matchWrap());
        LinearLayout strip = Shelf.stripBeside(this, tools);
        for (int i = 0; i < FILTERS.length; i++) {
            final int n = i;
            chips[i] = Ui.chip(this, (brief ? BRIEF : FILTERS)[i], i == filter, v -> { filter = n; for (int j = 0; j < chips.length; j++) Ui.setChip(chips[j], j == n); if (brief) downloaded(chips[3], n == 3); apply(); });
            chips[i].setContentDescription(brief && i == 1 ? "New, unplayed episodes" : FILTERS[i]);
            if (brief && i == 3) {                              // its own words would run off the small screen
                downloaded(chips[i], i == filter);
            }
            int air = Ui.dp(this, 11);
            if (!brief) chips[i].setPadding(air, 0, air, 0);
            if (Ui.tiny(this)) {                                // all four beside the sort button
                chips[i].setMinWidth(Ui.touch(this, 40));
                if (i != 3) chips[i].setPadding(Ui.touch(this, 8), 0, Ui.touch(this, 8), 0);
            }
            strip.addView(chips[i], Ui.margins(this, Ui.wrap(), Ui.tiny(this) ? 0 : 6, Ui.tiny(this) ? 3 : 6, 0, Ui.tiny(this) ? 2 : 6));
        }
        seasonChip = Ui.chip(this, "All seasons", false, v -> seasons());
        seasonChip.setVisibility(View.GONE);
        strip.addView(seasonChip, Ui.margins(this, Ui.wrap(), 8, 6, 0, 6));
        ImageView sort = Ui.iconButton(this, R.drawable.ic_sort, "Sort episodes", 44, 22, Ui.TEXT, v -> sort());
        tools.addView(sort, Ui.margins(this, (LinearLayout.LayoutParams) sort.getLayoutParams(), 0, 0, 6, 0));
        state = Ui.vertical(this);
        header.addView(state, Ui.matchWrap());
        return header;
    }

    /** The Downloaded chip on the small screen: its sign instead of the word. */
    private void downloaded(TextView t, boolean on) {
        android.graphics.drawable.Drawable d = getDrawable(R.drawable.ic_download).mutate();
        int size = Ui.dp(this, 20);
        d.setBounds(0, 0, size, size);
        d.setTint(on ? Ui.BG : Ui.TEXT);
        t.setText("");
        t.setCompoundDrawablesRelative(d, null, null, null);
        int side = Math.max(0, (Ui.touch(this, Ui.tiny(this) ? 40 : 44) - size) / 2);
        t.setPadding(side, 0, side, 0);
    }

    private void about() { new Sheet(this).header(show.imageUrl, show.name(), show.author).message(about).show(); }

    private void updateHeader() {
        boolean mine = store.isMine(show);
        follow.setText(mine ? "Following" : "Follow");
        follow.setBackground(Ui.round(this, 0x33FFFFFF, 34));
        follow.setContentDescription(mine ? "Following " + show.name() + ", press to unfollow" : "Follow " + show.name());
        if (!show.name().contentEquals(title.getText())) { title.setMaxLines(2); title.setText(show.name()); Ui.fit(title, Ui.compact(this) ? 22 : 24, Ui.compact(this) ? 17 : 20, 3); }
        String by = Rows.host(show);
        author.setText(by);
        author.setVisibility(by.isEmpty() ? View.GONE : View.VISIBLE);
        String f = all.isEmpty() ? "" : Ui.count(all.size(), "episode") + (all.get(0).pubMillis > 0 ? " \u00b7 " + Ui.day(this, all.get(0).pubMillis) : "");
        facts.setText(f);
        facts.setVisibility(f.isEmpty() || Ui.compact(this) && getResources().getConfiguration().fontScale >= 1.5f ? View.GONE : View.VISIBLE);
        blurb.setText(about);
        blurb.setVisibility(Ui.compact(this) || about.isEmpty() || findBox.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        Episode e = best();
        tools.setVisibility(all.isEmpty() && !loading ? View.GONE : View.VISIBLE);
        showStrip();
        if (e == null && !loading && tried) {
            play.setText(Ui.withIcon(play, R.drawable.ic_sync, "Try again"));
            play.setContentDescription("Try again");
            return;
        }
        final String label = e == null ? "Play" : Rows.isPlaying(e) ? "Pause" : (store.position(e.audioUrl) > 0 ? "Resume" : lib.oldestFirst(show.feedUrl) || e == following() ? "Play next" : "Play latest");
        long left = e != null && label.equals("Resume") && e.durationMs() > 0 ? (long) (e.durationMs() * (1 - Rows.heard(store, e))) : 0;
        String all = label + (left > 60000 ? " \u00b7 " + Ui.length(left) + " left" : "");
        int room = play.getWidth() - play.getPaddingLeft() - play.getPaddingRight() - Ui.dp(this, 28);
        if (room > 0 ? play.getPaint().measureText(all) > room : getResources().getConfiguration().fontScale > 1.2f) all = label;        // large text: the word matters more than the time
        play.setText(Ui.withIcon(play, label.equals("Pause") ? R.drawable.ic_pause_fill : R.drawable.ic_play_arrow_fill, all));
        play.setContentDescription(e == null ? "Play" : label + ": " + e.title);
    }

    /** What the big button plays: the loaded episode, else the last one left unfinished, else the next in order. */
    private Episode best() {
        for (Episode e : all) if (Rows.isCurrent(e)) return e;
        for (Episode h : lib.history()) {
            if (!Store.key(h.feedUrl).equals(show.key())) continue;
            if (!store.played(h.audioUrl) && store.position(h.audioUrl) > 0) for (Episode e : all) if (e.audioUrl.equals(h.audioUrl)) return e;
        }
        Episode on = following();
        if (on != null) return on;
        List<Episode> in = ordered();
        for (Episode e : in) if (!store.played(e.audioUrl)) return e;
        return in.isEmpty() ? null : in.get(0);
    }

    private void playBest() {
        Episode e = best();
        if (e == null) { if (!loading) load(); return; }
        if (Rows.isCurrent(e)) Rows.toggle(this); else Rows.play(this, e);
    }

    private List<Episode> ordered() {
        List<Episode> l = new ArrayList<>(all);
        if (lib.oldestFirst(show.feedUrl)) Collections.reverse(l);
        return l;
    }

    private boolean swiped;

    private void apply() {
        List<Episode> out = new ArrayList<>();
        for (Episode e : ordered()) {
            boolean ok = filter == 0 || filter == 1 && !store.played(e.audioUrl)
                    || filter == 2 && !store.played(e.audioUrl) && store.position(e.audioUrl) > 0
                    || filter == 3 && Downloads.state(this, e.audioUrl) == Downloads.DONE;
            if (ok && (season == 0 || e.season == season)) out.add(e);
        }
        if (!query.isEmpty()) {
            final List<Episode> in = out;
            final String q = query + "/" + filter + "/" + season, words = query;
            out = Search.episodes(in, words, 500);
            if (q.equals(noted)) { for (Episode e : inNotes) if (!out.contains(e) && in.contains(e)) out.add(e); }
            else {
                noted = q;
                inNotes = new ArrayList<>();
                Net.async(() -> Search.notes(in, words, 100), (l, e) -> { if (l != null && !l.isEmpty() && q.equals(noted) && !isFinishing()) { inNotes = l; apply(); } });
            }
        }
        boolean same = out.size() == adapter.items.size();
        for (int i = 0; same && i < out.size(); i++) same = out.get(i) == adapter.items.get(i);
        if (same) adapter.rebind(list); else adapter.set(out);
        if (out.size() > 2 && !Ui.keypad(this) && !swiped) { swiped = true; list.postDelayed(() -> { if (hasWindowFocus()) Ui.tip(this, "swipe", "Swipe an episode to the right to add it to Up Next", 2); }, 2500); }
        list.setFocusable(!out.isEmpty());          // with only the header in it, it would take the highlight and show none
        updateHeader();
        if (loading || all.isEmpty()) return;
        state.removeAllViews();
        if (out.isEmpty()) state.addView(Ui.message(this, R.drawable.ic_filter_list, !query.isEmpty() ? "No episode matches" : filter == 3 ? "No downloads from this show" : filter == 2 ? "Nothing started" : "All caught up",
                !query.isEmpty() ? "Try fewer words." : "Choose All to see every episode.", null, null));
    }

    private final Runnable search = () -> { apply(); if (find.hasFocus() && list.getFirstVisiblePosition() == 0) toTop(find); };
    /** Search words last looked for in the notes, and where they were found. */
    private String noted = "";
    private List<Episode> inNotes = new ArrayList<>();

    /** The episodes that follow this one, in the order shown. */
    List<Episode> after(Episode e) {
        int i = adapter.items.indexOf(e);
        return i < 0 ? new ArrayList<>() : new ArrayList<>(adapter.items.subList(i + 1, Math.min(adapter.items.size(), i + 31)));
    }

    /** Everything that came out before this one. */
    List<Episode> older(Episode e) {
        int i = all.indexOf(e);
        return i < 0 ? new ArrayList<>() : new ArrayList<>(all.subList(i + 1, all.size()));
    }

    /** In a show that goes in order: the one after the last finished, if they have got anywhere. */
    private Episode following() {
        if (!series) return null;
        for (Episode h : lib.history()) {
            if (!Store.key(h.feedUrl).equals(show.key()) || !store.played(h.audioUrl)) continue;
            for (int i = 0; i < all.size(); i++) if (all.get(i).audioUrl.equals(h.audioUrl)) {
                for (int j = i - 1; j >= 0; j--) if (!store.played(all.get(j).audioUrl)) return all.get(j);
                return null;
            }
        }
        return null;
    }

    private boolean series;

    private java.util.TreeSet<Integer> allSeasons() {
        java.util.TreeSet<Integer> s = new java.util.TreeSet<>();
        for (Episode e : all) if (e.season > 0) s.add(e.season);
        return s;
    }

    private void seasons() {
        Sheet s = new Sheet(this).title("Season").row(0, "All seasons", null, season == 0, () -> pickSeason(0));
        for (final int n : allSeasons()) s.row(0, "Season " + n, null, season == n, () -> pickSeason(n));
        s.show();
    }

    private void pickSeason(int n) {
        season = n;
        seasonChip.setText(n == 0 ? "All seasons" : "Season " + n);
        Ui.setChip(seasonChip, n > 0);
        apply();
    }

    /** Long shows: go to a year without paging through everything. */
    private void years() {
        java.util.LinkedHashMap<Integer, Integer> at = new java.util.LinkedHashMap<>();
        java.util.Calendar c = java.util.Calendar.getInstance();
        for (int i = 0; i < adapter.items.size(); i++) if (adapter.items.get(i).pubMillis > 0) {
            c.setTimeInMillis(adapter.items.get(i).pubMillis);
            if (!at.containsKey(c.get(java.util.Calendar.YEAR))) at.put(c.get(java.util.Calendar.YEAR), i);
        }
        Sheet s = new Sheet(this).title("Jump to");
        for (final java.util.Map.Entry<Integer, Integer> e : at.entrySet()) s.row(0, String.valueOf(e.getKey()), () -> {
            final int row = e.getValue() + list.getHeaderViewsCount();
            list.setSelection(row);
            list.post(() -> { View v = list.getChildAt(row - list.getFirstVisiblePosition()); if (v != null) v.requestFocus(); });
        });
        s.show();
    }

    private void openFind() {
        findBox.setVisibility(View.VISIBLE);
        follow2.setVisibility(View.GONE);
        blurb.setVisibility(View.GONE);
        for (View v : top3) v.setVisibility(View.GONE);
        list.setSelection(0);
        header.post(() -> toTop(find));
        find.requestFocus();
        find.postDelayed(() -> ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(find, 0), 100);
    }

    /** The very top, header and all: a list by itself goes only to the first thing that can be chosen. */
    private void toTop(final View focus) {
        list.setSelectionFromTop(1, header.getHeight());
        list.post(() -> { if (!list.isInTouchMode() || focus == find) focus.requestFocus(); });
    }

    private boolean atTop;           // the header was on the screen when it was last touched

    @Override protected void top() { toTop(findBox.getVisibility() == View.VISIBLE ? find : play); }

    private void hideKeyboard() { ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(find.getWindowToken(), 0); }

    private boolean toFirstRow() {
        if (adapter.items.isEmpty()) return false;
        View row = list.getChildAt(1 - list.getFirstVisiblePosition());
        if (row == null) { list.setSelectionFromTop(1, list.getHeight() / 3); list.post(() -> { View r = list.getChildAt(1 - list.getFirstVisiblePosition()); if (r != null) r.requestFocus(); }); return true; }
        if (!row.requestFocus()) return false;
        row.requestRectangleOnScreen(new android.graphics.Rect(0, 0, row.getWidth(), row.getHeight()), true);
        return true;
    }

    /**
     * Up and down inside the header. The list sees the header as one item and would jump past the
     * description, the filters and the sort button.
     */
    private boolean walkHeader(boolean down) {
        View f = getCurrentFocus();
        boolean inside = header.hasFocus();
        if (inside) {
            if (down && f == find && !query.isEmpty() && !adapter.items.isEmpty()) return toFirstRow();         // straight to what was found, as in Browse
            View to = android.view.FocusFinder.getInstance().findNextFocus(header, f, down ? View.FOCUS_DOWN : View.FOCUS_UP);
            if (to != null && to != f) {
                if (down && to.getParent() != null && isChip(to)) to = chips[filter];
                to.requestFocus();
                to.requestRectangleOnScreen(new android.graphics.Rect(0, -list.getPaddingTop() - Ui.dp(this, 8), to.getWidth(), to.getHeight()), true);
                return true;
            }
            if (down) return toFirstRow();
            (follow2.getVisibility() == View.VISIBLE ? follow2 : bar.getChildAt(0)).requestFocus();         // the list would go round to its first row
            return true;
        }
        if (down && bar.hasFocus() && list.getFirstVisiblePosition() == 0) {
            if (findBox.getVisibility() == View.VISIBLE) return find.requestFocus();
            if (play.isShown()) return play.requestFocus();
        }
        if (down || f == null || list.getFirstVisiblePosition() > 0 || f != list.getChildAt(1)) return false;
        chips[filter].requestFocus();
        chips[filter].requestRectangleOnScreen(new android.graphics.Rect(0, -list.getPaddingTop() - Ui.dp(this, 8), 1, chips[filter].getHeight()), true);
        return true;
    }

    private boolean isChip(View v) { for (View c : chips) if (c == v) return true; return false; }

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        int c = e.getKeyCode();
        if (adapter != null && e.getAction() == android.view.KeyEvent.ACTION_DOWN && !list.isInTouchMode()) {
            if ((c == android.view.KeyEvent.KEYCODE_DPAD_DOWN || c == android.view.KeyEvent.KEYCODE_DPAD_UP) && walkHeader(c == android.view.KeyEvent.KEYCODE_DPAD_DOWN)) {
                if (!(getCurrentFocus() instanceof EditText)) hideKeyboard();
                list.post(() -> Ui.uncover(this));
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    /** The search key looks in this show; a second press goes to all shows. */
    @Override public boolean onKeyDown(int code, android.view.KeyEvent e) {
        View row = code == android.view.KeyEvent.KEYCODE_7 && !(getCurrentFocus() instanceof EditText) ? list.getFocusedChild() : null;
        if (row != null && row.getTag(R.id.episode) instanceof Episode) {              // as in New episodes
            Episode x = (Episode) row.getTag(R.id.episode);
            Menus.played(this, x, !store.played(x.audioUrl), () -> { apply(); updateHeader(); });
            return true;
        }
        if (code == android.view.KeyEvent.KEYCODE_STAR && adapter != null && !(getCurrentFocus() instanceof EditText) && findBox.getVisibility() != View.VISIBLE) { openFind(); return true; }
        return super.onKeyDown(code, e);
    }

    private void sort() {
        final String f = show.feedUrl;
        boolean old = lib.oldestFirst(f);
        new Sheet(this).title("Sort episodes")
                .row(0, "Newest first", null, !old, () -> { lib.setOldestFirst(f, false); apply(); })
                .row(0, "Oldest first", null, old, () -> { lib.setOldestFirst(f, true); apply(); }).show();
    }

    @Override protected void menu() {
        final String f = show.feedUrl;
        final int[] secs = {0, 5, 10, 15, 20, 30, 45, 60, 90, 120, 180};
        float sp = lib.showSpeed(f);
        Sheet m = new Sheet(this).header(show.imageUrl, show.name(), Rows.host(show));
        m.row(R.drawable.ic_search, "Search this show", this::openFind);
        if (!about.isEmpty()) m.row(R.drawable.ic_info, "About this show", this::about);
        m.row(R.drawable.ic_sort, "Sort episodes", lib.oldestFirst(f) ? "Oldest first" : "Newest first", false, this::sort)
                .row(R.drawable.ic_calendar_month, "Jump to a year", this::years)
                .row(R.drawable.ic_download, "Auto-download new episodes", lib.autoDownload(f) ? "On" : "Off", false, () -> {
                    boolean on = !lib.autoDownload(f);
                    lib.setAutoDownload(f, on);
                    if (on) { store.setMine(f, true); newest(); updateHeader(); }
                    Ui.toast(this, on ? "New episodes will download by themselves" : "Auto-download is off");
                })
                .row(R.drawable.ic_download_done_fill, "Download several\u2026", this::several)
                .row(R.drawable.ic_playlist_add, "New episodes in Up Next", QUEUE[lib.autoQueue(f)], false, () -> {
                    Sheet k = new Sheet(this).title("Put new episodes in Up Next");
                    for (int i = 0; i < 3; i++) { final int n = i; k.row(0, QUEUE[i], null, lib.autoQueue(f) == i, () -> { lib.setAutoQueue(f, n); if (n > 0) store.setMine(f, true); updateHeader(); }); }
                    k.show();
                })
                .row(R.drawable.ic_inventory_2, "Keep downloads", keep(lib.keepNewest(f)), false, () -> {
                    Sheet k = new Sheet(this).title("Keep downloads");
                    for (final int n : new int[]{0, 1, 3, 5, 10}) k.row(0, keep(n), null, n == lib.keepNewest(f), () -> {
                        final int was = lib.keepNewest(f);
                        lib.setKeepNewest(f, n);
                        final int gone = Feeds.extra(this, f, true).size();
                        if (gone == 0) return;
                        lib.setKeepNewest(f, was);
                        Ui.confirm(this, "Delete " + Ui.count(gone, "download") + "?", "Older downloads of this show will be removed. Saved episodes stay.", "Delete", () -> { lib.setKeepNewest(f, n); Feeds.trim(this, f, true); apply(); });
                    });
                    k.show();
                })
                .row(R.drawable.ic_notifications, "New episode alerts", !lib.newEpisodeAlerts() ? "Off in Settings" : !Ui.canNotify(this) ? "Blocked" : lib.alertsFor(f) ? "On" : "Off", false, () -> {
                    if (!lib.newEpisodeAlerts()) { startActivity(new android.content.Intent(this, SettingsActivity.class)); return; }
                    if (!Ui.canNotify(this)) { Ui.allowNotify(this); return; }
                    lib.setAlertsFor(f, !lib.alertsFor(f));
                    Ui.toast(this, lib.alertsFor(f) ? "You'll be told about new episodes" : "No alerts for this show");
                })
                .row(R.drawable.ic_speed, "Speed for this show", sp > 0 ? Pickers.speed(sp) : "Default", false, () -> Pickers.speed(this, "Speed for this show", lib.speedFor(f), true, v -> {
                    lib.setShowSpeed(f, v);
                    PlayerService ps = PlayerService.get();
                    if (ps != null && ps.show() != null && Store.key(ps.show().feedUrl).equals(show.key())) ps.setSpeed(lib.speedFor(f));
                }))
                .row(R.drawable.ic_forward_media, "Skip intro", secs(lib.introSec(f)), false, () -> Pickers.seconds(this, "Skip the first\u2026", lib.introSec(f), secs, v -> lib.setIntroSec(f, v)))
                .row(R.drawable.ic_skip_next_fill, "Skip outro", secs(lib.outroSec(f)), false, () -> Pickers.seconds(this, "Skip the last\u2026", lib.outroSec(f), secs, v -> lib.setOutroSec(f, v)))
                .row(R.drawable.ic_sync, "Check for new episodes", this::load)
                .row(R.drawable.ic_done_all, "Mark all as played", () -> Ui.confirm(this, "Mark all as played?", "Every episode of this show will be marked as played.", "Mark played",
                        () -> {
                            final List<Episode> marked = store.setAllPlayed(all, true);
                            final Runnable back = Downloads.played(this, marked);
                            apply();
                            Ui.snack(this, Ui.count(marked.size(), "episode") + " marked as played", "Undo", () -> { store.setAllPlayed(marked, false); back.run(); apply(); });
                        }))
                .row(R.drawable.ic_format_list_bulleted, "More like this", () -> { if (show.topics.isEmpty()) Ui.toast(this, "Nothing similar yet"); else ShowListActivity.open(this, show.topics.get(0)); });
        Menus.host(this, m, show);
        m.row(R.drawable.ic_share, "Share show", () -> Menus.shareShow(this, show))
                .row(R.drawable.ic_block, "Block on this phone", () -> Menus.block(this, show, this::finish))
                .show();
    }

    private static final String[] QUEUE = {"No", "First", "Last"};

    /** For a flight, Yom Tov, or a whole masechta. */
    private void several() {
        final List<Episode> l = new ArrayList<>();
        for (Episode e : adapter.items) if (!store.played(e.audioUrl) && Downloads.state(this, e.audioUrl) == Downloads.NONE) l.add(e);
        if (l.isEmpty()) { Ui.toast(this, "Nothing left to download here"); return; }
        Sheet s = new Sheet(this).title("Download from the top of the list");
        for (int n : new int[]{5, 10, 25, l.size()}) {
            if (n > l.size() || n < l.size() && n == 0) continue;
            final List<Episode> some = l.subList(0, n);
            long t = 0;
            for (Episode e : some) t += e.durationMs();
            final Runnable go = () -> Downloads.startAll(this, some, (k, err) -> { if (isFinishing()) return; apply(); Ui.toast(this, lib.wifiOnly() && !Downloads.onWifi(this) ? "Will download on Wi-Fi" : "Downloading " + Ui.count(k == null ? 0 : k, "episode")); });
            if (n == l.size() || n < l.size()) s.row(0, n == l.size() ? "All " + n + " unplayed" : "Next " + n, Ui.length(t), false, n <= 25 ? go : () -> Ui.confirm(this, "Download " + some.size() + " episodes?", "They may take a lot of space on this phone.", "Download", go));
            if (n == l.size()) break;
        }
        s.show();
    }

    private static String keep(int n) { return n == 0 ? "All" : n == 1 ? "Newest only" : "Newest " + n; }

    private static String secs(int s) { return s == 0 ? "Off" : s + " sec"; }

    /** Auto-download: fetch the newest unplayed episode if it isn't downloaded yet. */
    private void newest() {
        if (!lib.autoDownload(show.feedUrl) || !store.isMine(show) || all.isEmpty()) return;
        Episode e = all.get(0);
        if (!store.played(e.audioUrl) && Downloads.state(this, e.audioUrl) == Downloads.NONE) { e.auto = true; Downloads.start(this, e); }
    }

    /** Gets the titles ready for searching while still in the background. */
    private static FeedParser.Feed folded(FeedParser.Feed f) { if (f != null) for (int i = 0; i < f.episodes.size(); i++) { f.episodes.get(i).folded(); if (i < 30) f.episodes.get(i).blurb(); } return f; }

    private void load() {
        if (loading) return;
        loading = true;
        updateHeader();
        state.removeAllViews();
        if (all.isEmpty()) state.addView(Rows.skeleton(this, 5, false), Ui.matchWrap());
        // show the saved copy at once, then the fresh one
        Net.async(() -> all.isEmpty() ? folded(FeedParser.cached(this, show.feedUrl)) : null, (f, e) -> {
            if (isFinishing()) return;
            if (f != null && all.isEmpty()) take(f);
            Net.async(() -> folded(FeedParser.load(this, show.feedUrl)), (g, err) -> {
                if (isFinishing()) return;
                loading = false;
                tried = true;
                state.removeAllViews();
                if (g == null) {
                    if (all.isEmpty()) state.addView(Ui.message(this, R.drawable.ic_cloud_off, "Couldn't load episodes",
                            offline ? "You're offline. They'll appear here once there is a connection." : "Check your connection and try again.", null, null));
                    updateHeader();
                    return;
                }
                take(g);
                if (g.fromCache && !Base.offline) Ui.toast(this, Downloads.online(this) ? "This show's feed has a problem. Showing the last saved list." : "You're offline. Showing the last saved list.");
                if (all.isEmpty()) state.addView(Ui.message(this, R.drawable.ic_podcasts, "No episodes yet", "This show hasn't published anything playable.", null, null));
            });
        });
    }

    /** Drops the "Become a supporter: https://..." lines that hosting companies add. */
    static String tidy(String s) {
        StringBuilder out = new StringBuilder();
        for (String line : s.split("\n")) if (!line.matches("(?i).*(become a supporter|support this podcast|learn more about your ad choices|hosted on acast|privacy policy|megaphone\\.fm/adchoices).*")) out.append(line).append('\n');
        return out.toString().trim();
    }

    private LinearLayout more;

    /** "More like this" under the last episode. */
    private void moreLikeThis() {
        if (more.getChildCount() > 0 || show.topics.isEmpty()) return;
        final String t = show.topics.get(0);
        List<Show> l = new ArrayList<>();
        l.addAll(store.like(show, 12));
        if (l.size() < 3 || Topics.byId(t) == null) return;
        more.addView(Shelf.header(this, "More like this", Topics.byId(t).name, v -> ShowListActivity.open(this, t)), Shelf.gapAbove(this));
        Shelf.shows(this, more, l, null);
    }

    private void take(FeedParser.Feed f) {
        store.updateMeta(show.feedUrl, f.title, f.author, f.imageUrl);
        if (show.author.isEmpty()) show.author = f.author;
        if (show.title.isEmpty()) show.title = f.title;
        String d = tidy(FeedParser.plain(f.description));
        if (d.length() > about.length()) about = d;
        if (show.imageUrl.isEmpty() && !f.imageUrl.isEmpty()) show.imageUrl = f.imageUrl;
        ImageLoader.load(this, show.imageUrl, show.name(), art, art.getLayoutParams().width, (c, b) -> tint(c));
        all.clear();
        for (Episode ep : f.episodes) all.add(ep.withShow(show));
        series = Series.inOrder(all);
        state.removeAllViews();
        noted = "";                                  // the episodes are new objects: look through their notes again
        lib.setSerial(show.feedUrl, f.serial);
        seasonChip.setVisibility(allSeasons().size() > 1 ? View.VISIBLE : View.GONE);
        moreLikeThis();
        apply();
        focusPlay();
    }

    @Override protected void onConnection() { if (adapter == null) return; if (all.isEmpty() && !offline) load(); else apply(); }

    @Override protected boolean stillAllowed() { return show == null || store.isAllowed(show.feedUrl); }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("filter", filter);
        b.putInt("season", season);
        b.putString("query", query);
    }

    @Override protected void onDownloads() { if (adapter != null) adapter.rebind(list); }

    @Override public void onStateChanged() { if (adapter != null) { adapter.rebind(list); updateHeader(); } }

    @Override protected void onResume() { super.onResume(); if (adapter == null) return; if (!store.isAllowed(show.feedUrl)) finish(); else apply(); }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (findBox != null && findBox.getVisibility() == View.VISIBLE) {
            find.setText("");
            findBox.setVisibility(View.GONE);
            follow2.setVisibility(View.VISIBLE);
            for (View v : top3) v.setVisibility(View.VISIBLE);
            updateHeader();
            hideKeyboard();
            header.post(() -> toTop(play));
            return;
        }
        super.onBackPressed();
    }
}
