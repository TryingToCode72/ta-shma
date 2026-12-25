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
    static final String POPULAR = "popular", ALL = "all", HOST = "host:";
    private String topic;
    private ListView list;
    private Rows.Adapter<Show> adapter;
    private boolean az;

    static void open(Activity a, String topic) { a.startActivity(new Intent(a, ShowListActivity.class).putExtra("topic", topic)); }

    /** From the welcome page: a tap or OK follows instead of opening. */
    static void pick(Activity a, String topic) { a.startActivity(new Intent(a, ShowListActivity.class).putExtra("topic", topic).putExtra("pick", true)); }

    @Override protected int tab() { return NavBar.BROWSE; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        topic = getIntent().getStringExtra("topic");
        if (topic == null) topic = ALL;
        Topics.Topic t = Topics.byId(topic);
        final int bar0 = topic.indexOf('|');
        String name = topic.startsWith(HOST) ? topic.substring(bar0 + 1) : t != null ? t.name : topic.equals(POPULAR) ? "Popular on Ta Shma" : "All shows";
        int color = t != null ? t.color : topic.equals(POPULAR) ? Topics.POPULAR : 0xFF3D4453;

        LinearLayout page = Ui.vertical(this);
        page.setBackground(Tint.header(color, 0.6f, Ui.dp(this, 230)));
        View sort = Ui.iconButton(this, R.drawable.ic_sort, "Sort", v -> sort());
        page.addView(topBar(name, topic.equals(ALL) ? new View[]{Ui.iconButton(this, R.drawable.ic_sort, "Jump to a letter", v -> letters())} : new View[]{sort}), Ui.matchWrap());
        list = Rows.list(this);
        list.setFastScrollEnabled(topic.equals(ALL));
        final boolean pick = getIntent().getBooleanExtra("pick", false);
        if (pick || Ui.compact(this) && Ui.keypad(this)) {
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
        page.addView(list, Ui.fill());
        frame(page, true, !Ui.compact(this));
        fill();
        list.requestFocus();
    }

    private int size;

    /** A show was followed, or blocked and so no longer here. */
    private void changed() { if (store.shows().size() != size) fill(); else adapter.rebind(list); }

    private void fill() {
        size = store.shows().size();
        List<Show> l = topic.equals(POPULAR) ? store.popular(200) : topic.equals(ALL) ? store.shows() : topic.startsWith(HOST) ? store.byHost(topic.substring(HOST.length(), topic.indexOf('|'))) : store.inTopic(topic);
        if (az) { l = new ArrayList<>(l); Collections.sort(l, (x, y) -> x.title.compareToIgnoreCase(y.title)); }
        adapter.set(l);
    }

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
