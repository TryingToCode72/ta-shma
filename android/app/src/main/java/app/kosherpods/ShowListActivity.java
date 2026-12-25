package app.kosherpods;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ListView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One Browse topic, the popular list, or every allowed show. */
public class ShowListActivity extends Base {
    static final String POPULAR = "popular", ALL = "all", MINE = "mine", HOST = "host:";
    private String topic;
    private ListView list;
    private Rows.Adapter<Show> adapter;
    private boolean az;

    static void open(Activity a, String topic) { a.startActivity(new Intent(a, ShowListActivity.class).putExtra("topic", topic)); }

    /** From the welcome page: a tap or OK follows instead of opening. */
    static void pick(Activity a, String topic) { a.startActivity(new Intent(a, ShowListActivity.class).putExtra("topic", topic).putExtra("pick", true).putExtra("find", topic.equals(ALL))); }

    /** The shows they follow, with the search open. */
    static void mine(Activity a) { a.startActivity(new Intent(a, ShowListActivity.class).putExtra("topic", MINE).putExtra("find", true)); }

    @Override protected int tab() { return MINE.equals(getIntent().getStringExtra("topic")) ? NavBar.LIBRARY : NavBar.BROWSE; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        topic = getIntent().getStringExtra("topic");
        if (topic == null) topic = ALL;
        Topics.Topic t = Topics.byId(topic);
        final int bar0 = topic.indexOf('|');
        String name = topic.startsWith(HOST) ? topic.substring(bar0 + 1) : t != null ? t.name : topic.equals(POPULAR) ? "Popular on Ta Shma" : topic.equals(MINE) ? "Your shows" : "All shows";
        int color = t != null ? t.color : topic.equals(POPULAR) ? Topics.POPULAR : 0xFF3D4453;

        LinearLayout page = Ui.vertical(this);
        page.setBackground(Tint.header(color, 0.6f, Ui.dp(this, 230)));
        View sort = Ui.iconButton(this, R.drawable.ic_sort, "Sort", v -> sort());
        page.addView(topBar(name, topic.equals(ALL) ? new View[]{glass = glass(), Ui.iconButton(this, R.drawable.ic_sort, "Jump to a letter", v -> letters())} : new View[]{glass = glass(), sort}), Ui.matchWrap());
        find = Ui.field(this, "Search " + (topic.equals(ALL) ? "all shows" : topic.equals(MINE) ? "your shows" : "in " + name));
        findBox = Ui.searchBox(this, find);
        findBox.setVisibility(getIntent().getBooleanExtra("find", false) ? View.VISIBLE : View.GONE);
        if (findBox.getVisibility() == View.VISIBLE) glass.setVisibility(View.GONE);
        page.addView(findBox, Ui.margins(this, Ui.matchWrap(), 16, 2, 16, 6));
        find.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int a, int c, int d) { }
            @Override public void onTextChanged(CharSequence x, int a, int c, int d) { }
            @Override public void afterTextChanged(android.text.Editable x) { find.removeCallbacks(refill); find.postDelayed(refill, 150); }
        });
        find.setOnEditorActionListener((v, id, e) -> { keyboard(false); list.requestFocus(); return true; });
        find.setOnKeyListener((v, code, e) -> {
            if (code != android.view.KeyEvent.KEYCODE_DPAD_DOWN || e.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
            keyboard(false);
            return list.requestFocus();
        });
        if (t != null) {
            final List<Object[]> in = Topics.within(topic, store.inTopic(topic));
            if (in.size() > 1) {
                in.add(0, new Object[]{"All", null});
                LinearLayout strip = Shelf.strip(this, page);
                final android.widget.TextView[] chips = new android.widget.TextView[in.size()];
                for (int i = 0; i < chips.length; i++) {
                    final int n = i;
                    chips[i] = Ui.chip(this, (String) in.get(i)[0], i == 0, v -> {
                        only = (java.util.regex.Pattern) in.get(n)[1];
                        for (int j = 0; j < chips.length; j++) Ui.setChip(chips[j], j == n);
                        chosen = chips[n];
                        fill();
                        list.setSelection(0);
                    });
                    strip.addView(chips[i], Ui.margins(this, Ui.wrap(), i == 0 ? 6 : 8, 0, 0, 4));
                    if (i == 0) chosen = chips[0];
                }
            }
        }
        list = Rows.list(this);
        list.setFastScrollEnabled(topic.equals(ALL));
        final boolean pick = getIntent().getBooleanExtra("pick", false);
        if (pick || Ui.compact(this) && Ui.keypad(this) && Ui.first(this, "follow", 4)) {
            android.widget.TextView hint = Ui.text(this, pick ? "Choose a show to follow it" : "Press \u25b8 to follow and more", 13, Ui.SUBTLE, Ui.REGULAR);
            hint.setPadding(Ui.edge(this), 0, Ui.edge(this), Ui.dp(this, 6));
            page.addView(hint);
        }
        adapter = new Rows.Adapter<Show>() {
            @Override View row(View convert, Show s, int pos) {
                View v = Rows.show(ShowListActivity.this, convert, s, null, x -> Rows.open(ShowListActivity.this, s), () -> changed());
                if (pick) v.setOnClickListener(x -> ((Rows.Holder) v.getTag()).more.performClick());
                return v;
            }
            @Override String id(Show s) { return s.key(); }
        };
        list.setAdapter(adapter);
        holder = new android.widget.FrameLayout(this);
        holder.addView(list);
        page.addView(holder, Ui.fill());
        frame(page, true, !Ui.compact(this));
        fill();
        if (findBox.getVisibility() == View.VISIBLE) openFind(); else list.requestFocus();
    }

    private View chosen;               // the filter in use

    /** Up from the first show goes to the filter in use, not to whichever is nearest. */
    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (e.getKeyCode() == android.view.KeyEvent.KEYCODE_DPAD_UP && e.getAction() == android.view.KeyEvent.ACTION_DOWN && chosen != null && list.getFocusedChild() != null
                && list.getPositionForView(list.getFocusedChild()) == 0 && chosen.requestFocus()) return true;
        return super.dispatchKeyEvent(e);
    }

    private android.widget.EditText find;
    private View findBox;
    private java.util.regex.Pattern only;
    private final Runnable refill = this::fill;

    private View glass;              // gone while the box is open: one magnifier is enough

    private View glass() { return Ui.iconButton(this, R.drawable.ic_search, "Search in this list", v -> openFind()); }

    private void keyboard(boolean on) {
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (on) im.showSoftInput(find, 0); else im.hideSoftInputFromWindow(find.getWindowToken(), 0);
    }

    private void openFind() {
        findBox.setVisibility(View.VISIBLE);
        glass.setVisibility(View.GONE);
        find.requestFocus();
        find.postDelayed(() -> keyboard(true), 120);
    }

    /** The search key looks in this list. */
    @Override public boolean onKeyDown(int code, android.view.KeyEvent e) {
        if (code == android.view.KeyEvent.KEYCODE_STAR && !(getCurrentFocus() instanceof android.widget.EditText)) { openFind(); return true; }
        return super.onKeyDown(code, e);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (findBox.getVisibility() != View.VISIBLE || getIntent().getBooleanExtra("find", false) && find.length() == 0) { super.onBackPressed(); return; }
        find.setText("");
        if (!getIntent().getBooleanExtra("find", false)) { findBox.setVisibility(View.GONE); glass.setVisibility(View.VISIBLE); }
        fill();
        list.requestFocus();
    }

    private int size;

    /** A show was followed, or blocked and so no longer here. */
    private void changed() { if (store.shows().size() != size || topic.equals(MINE)) fill(); else adapter.rebind(list); }

    private void fill() {
        size = store.shows().size();
        List<Show> l = topic.equals(POPULAR) ? store.popular(200) : topic.equals(ALL) ? store.shows() : topic.equals(MINE) ? store.myShows() : topic.startsWith(HOST) ? store.byHost(topic.substring(HOST.length(), topic.indexOf('|'))) : store.inTopic(topic);
        if (only != null) { List<Show> some = new ArrayList<>(); for (Show s : l) if (only.matcher(s.title).find()) some.add(s); l = some; }
        String q = find == null ? "" : find.getText().toString().trim();
        if (!q.isEmpty()) l = Search.shows(l, q);
        else if (az) { l = new ArrayList<>(l); Collections.sort(l, (x, y) -> x.title.compareToIgnoreCase(y.title)); }
        adapter.set(l);
        if (none != null) { holder.removeView(none); none = null; }
        if (l.isEmpty()) holder.addView(none = Ui.message(this, R.drawable.ic_search, q.isEmpty() ? "No shows here" : "Nothing for \u201c" + q + "\u201d",
                q.isEmpty() ? "Choose All to see every show in this topic." : "Try another spelling, or part of the name.", null, null));
    }

    private android.widget.FrameLayout holder;
    private View none;

    private void sort() {
        new Sheet(this).title("Sort by")
                .row(0, "Best known first", null, !az, () -> { az = false; fill(); list.setSelection(0); })
                .row(0, "A\u2013Z", null, az, () -> { az = true; fill(); list.setSelection(0); }).show();
    }

    @Override protected void menu() { if (topic.equals(ALL)) letters(); else sort(); }

    /** All shows: first letters as chips. */
    private void letters() {
        final java.util.LinkedHashMap<String, Integer> at = new java.util.LinkedHashMap<>();
        for (int i = 0; i < adapter.items.size(); i++) {
            String t = adapter.items.get(i).title.trim();
            String l = t.isEmpty() || !Character.isLetter(t.charAt(0)) ? "#" : t.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
            if (!at.containsKey(l)) at.put(l, i);
        }
        final Sheet s = new Sheet(this).title("Jump to");
        LinearLayout box = Ui.vertical(this), row = null;
        int n = 0;
        for (final java.util.Map.Entry<String, Integer> e : at.entrySet()) {
            if (n % 6 == 0) box.addView(row = Ui.horizontal(this), Ui.matchWrap());
            android.widget.TextView c = Ui.chip(this, e.getKey(), false, v -> { s.dismiss(); list.setSelection(e.getValue()); list.requestFocus(); });
            c.setPadding(0, 0, 0, 0);
            row.addView(c, Ui.margins(this, Ui.weight(1), 3, 2, 3, 2));
            if (n++ == 0) s.focus(c);
        }
        for (; n % 6 != 0; n++) row.addView(new View(this), Ui.margins(this, Ui.weight(1), 3, 2, 3, 2));
        s.view(box).show();
    }

    @Override protected void onResume() { super.onResume(); changed(); }
}
