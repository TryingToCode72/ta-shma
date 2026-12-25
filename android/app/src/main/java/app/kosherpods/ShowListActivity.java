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
    static final String POPULAR = "popular", ALL = "all";
    private String topic;
    private ListView list;
    private Rows.Adapter<Show> adapter;
    private boolean az;

    static void open(Activity a, String topic) { a.startActivity(new Intent(a, ShowListActivity.class).putExtra("topic", topic)); }

    @Override protected int tab() { return NavBar.BROWSE; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        topic = getIntent().getStringExtra("topic");
        if (topic == null) topic = ALL;
        Topics.Topic t = Topics.byId(topic);
        String name = t != null ? t.name : topic.equals(POPULAR) ? "Popular on Ta Shma" : "All shows";
        int color = t != null ? t.color : topic.equals(POPULAR) ? 0xFF8A5A00 : 0xFF3D4453;

        LinearLayout page = Ui.vertical(this);
        page.setBackground(Tint.header(color, 0.6f, Ui.dp(this, 230)));
        View sort = Ui.iconButton(this, R.drawable.ic_sort, "Sort", v -> sort());
        page.addView(topBar(name, topic.equals(ALL) ? new View[0] : new View[]{sort}), Ui.matchWrap());
        list = Rows.list(this);
        list.setFastScrollEnabled(topic.equals(ALL));
        adapter = new Rows.Adapter<Show>() {
            @Override View row(View convert, Show s, int pos) {
                View v = Rows.show(ShowListActivity.this, convert, s, null, x -> Rows.open(ShowListActivity.this, s), () -> changed());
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
        List<Show> l = topic.equals(POPULAR) ? store.popular(200) : topic.equals(ALL) ? store.shows() : store.inTopic(topic);
        if (az) { l = new ArrayList<>(l); Collections.sort(l, (x, y) -> x.title.compareToIgnoreCase(y.title)); }
        adapter.set(l);
    }

    private void sort() {
        new Sheet(this).title("Sort by")
                .row(0, "Best known first", null, !az, () -> { az = false; fill(); list.setSelection(0); })
                .row(0, "A\u2013Z", null, az, () -> { az = true; fill(); list.setSelection(0); }).show();
    }

    @Override protected void menu() { if (!topic.equals(ALL)) sort(); }

    @Override protected void onResume() { super.onResume(); changed(); }
}
