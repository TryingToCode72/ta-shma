package app.kosherpods;

import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Approve a new show: one box takes a name to search for, or an RSS link.
 * Results can only be approved here, never played.
 */
public class AddShowActivity extends Base {
    private EditText field;
    private TextView hint;
    private ListView list;
    private FrameLayout holder;
    private View over;
    private Rows.Adapter<Show> adapter;

    /** Set by open(), which is only called after the PIN. Android may also try to bring this screen back by itself. */
    private static boolean unlocked;

    static void open(android.app.Activity a) {
        unlocked = true;
        a.startActivity(new android.content.Intent(a, AddShowActivity.class));
    }

    @Override protected void onStop() {
        super.onStop();
        if (isChangingConfigurations()) return;
        unlocked = false;
        finish();                       // leaving the app or the screen locks it again
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!unlocked && store.hasPin()) { finish(); return; }
        LinearLayout page = Ui.vertical(this);
        page.addView(topBar("Add a show"), Ui.matchWrap());
        LinearLayout row = Ui.horizontal(this);
        field = Ui.field(this, "Show name or RSS link");
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        field.setOnEditorActionListener((v, id, e) -> { go(); return true; });
        row.addView(field, Ui.weight(1));
        row.addView(Ui.primary(this, "Search", v -> go()), Ui.margins(this, Ui.wrap(), 8, 0, 0, 0));
        page.addView(row, Ui.margins(this, Ui.matchWrap(), 16, 4, 16, 0));
        hint = Ui.text(this, "Pick a show to review and approve it. Nothing plays until you approve.", 13, Ui.SUBTLE, Ui.REGULAR);
        hint.setLineSpacing(0, 1.2f);
        page.addView(hint, Ui.margins(this, Ui.matchWrap(), 16, 10, 16, 6));
        holder = new FrameLayout(this);
        list = Rows.list(this);
        adapter = new Rows.Adapter<Show>() {
            @Override View row(View convert, Show s, int pos) {
                View v = Rows.show(AddShowActivity.this, convert, s, null, x -> review(s.feedUrl, s), null);
                boolean ok = store.isAllowed(s.feedUrl);
                Rows.Holder h = (Rows.Holder) v.getTag();
                Ui.setIcon(h.more, ok ? R.drawable.ic_check_circle_fill : R.drawable.ic_add_circle, ok ? Ui.TEXT : Ui.SUBTLE, ok ? "Already allowed" : "Review " + s.name());
                h.more.setOnClickListener(x -> review(s.feedUrl, s));
                v.setOnLongClickListener(null);                // not allowed yet, so there is nothing to follow or block
                v.setLongClickable(false);
                v.setOnFocusChangeListener(null);
                v.setOnKeyListener((w, code, ev) -> {
                    if (code != android.view.KeyEvent.KEYCODE_DPAD_RIGHT) return false;
                    if (ev.getAction() == android.view.KeyEvent.ACTION_DOWN && ev.getRepeatCount() == 0) w.performClick();
                    return true;
                });
                return v;
            }
            @Override String id(Show s) { return s.key(); }
        };
        list.setAdapter(adapter);
        holder.addView(list);
        page.addView(holder, Ui.fill());
        frame(page, false, false);
        field.requestFocus();
    }

    private void over(View v) {
        if (over != null) holder.removeView(over);
        over = v;
        if (v != null) holder.addView(v);
    }

    private void go() {
        final String q = field.getText().toString().trim();
        if (q.isEmpty()) return;
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(field.getWindowToken(), 0);
        if (q.contains("://") || q.matches("\\S+\\.\\S+/\\S*")) review(Store.normalize(q), null);
        else search(q);
    }

    private void review(final String feedUrl, final Show hintShow) {
        if (store.isAllowed(feedUrl)) {
            store.setMine(feedUrl, true);
            Rows.open(this, store.find(feedUrl));
            return;
        }
        Ui.toast(this, "Checking the feed\u2026");
        Net.async(() -> FeedParser.parse(Net.get(feedUrl)), (f, e) -> {
            if (isFinishing() || isDestroyed()) return;
            if (f == null) { Ui.toast(this, "That link isn't a podcast feed, or it can't be reached."); return; }
            final Show s = new Show(feedUrl, !f.title.isEmpty() ? f.title : hintShow != null ? hintShow.title : feedUrl,
                    !f.author.isEmpty() ? f.author : hintShow != null ? hintShow.author : "",
                    !f.imageUrl.isEmpty() ? f.imageUrl : hintShow != null ? hintShow.imageUrl : "");
            String about = FeedParser.plain(f.description);
            s.about = about.length() > 220 ? about.substring(0, 220) + "\u2026" : about;
            new Sheet(this).header(s.imageUrl, s.title, s.author)
                    .message(Ui.count(f.episodes.size(), "episode") + (about.isEmpty() ? "" : "\n\n" + (about.length() > 500 ? about.substring(0, 500) + "\u2026" : about)) + "\n\n" + feedUrl)
                    .action("Approve", () -> { store.add(s); Rows.open(this, s); finish(); }).show();
        });
    }

    private void search(final String q) {
        adapter.set(new ArrayList<>());
        over(Rows.skeleton(this, 5, true));
        Net.async(() -> {
            JSONObject o = new JSONObject(new String(Net.get("https://itunes.apple.com/search?media=podcast&entity=podcast&limit=30&term=" + URLEncoder.encode(q, "UTF-8")), "UTF-8"));
            JSONArray arr = o.optJSONArray("results");
            List<Show> out = new ArrayList<>();
            if (arr != null) for (int i = 0; i < arr.length(); i++) {
                JSONObject r = arr.getJSONObject(i);
                String feed = r.optString("feedUrl", "");
                if (!feed.isEmpty()) out.add(new Show(feed, r.optString("collectionName"), r.optString("artistName"), r.optString("artworkUrl600", r.optString("artworkUrl100"))));
            }
            return out;
        }, (r, e) -> {
            if (isFinishing() || isDestroyed()) return;
            over(null);
            if (r != null) adapter.set(r);
            if (e != null) over(Ui.message(this, R.drawable.ic_cloud_off, "Search didn't work", "Check your connection and try again.", "Try again", v -> search(q)));
            else if (r.isEmpty()) over(Ui.message(this, R.drawable.ic_search, "No shows found", "Try another spelling, or paste the show's RSS link.", null, null));
        });
    }
}
