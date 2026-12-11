package app.kosherpods;

import android.app.Activity;
import android.app.ProgressDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Approve a new show, either by pasting its RSS link or by searching and
 * picking a result. Search results can only be approved here, never played.
 */
public class AddShowActivity extends Activity {
    private Store store;
    private EditText urlField, searchField;
    private TextView status;
    private final List<Show> results = new ArrayList<>();
    private BaseAdapter adapter;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        setTitle("");
        getActionBar().setDisplayHomeAsUpEnabled(true);
        getActionBar().setElevation(0);

        LinearLayout root = Ui.vertical(this, 16);

        root.addView(Ui.heading(this, "Approve a show"));
        TextView sp0 = new TextView(this); sp0.setHeight(Ui.dp(this, 14)); root.addView(sp0);
        root.addView(Ui.label(this, "Paste an RSS feed link"));
        LinearLayout urlRow = Ui.horizontal(this);
        urlField = Ui.field(this, "https://example.com/feed.xml");
        urlField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlField.setImeOptions(EditorInfo.IME_ACTION_GO);
        urlRow.addView(urlField, Ui.weight(1));
        Button check = Ui.primary(this, "Check");
        urlRow.addView(check);
        root.addView(urlRow, Ui.matchWrap());

        TextView gap = new TextView(this);
        gap.setHeight(Ui.dp(this, 20));
        root.addView(gap);

        root.addView(Ui.label(this, "Or search, then approve"));
        LinearLayout searchRow = Ui.horizontal(this);
        searchField = Ui.field(this, "Show name");
        searchField.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchRow.addView(searchField, Ui.weight(1));
        Button search = Ui.primary(this, "Search");
        searchRow.addView(search);
        root.addView(searchRow, Ui.matchWrap());

        status = Ui.text(this, "Search results can't be played. Tap one to approve it first.", 13, Ui.SUBTLE, false);
        status.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        root.addView(status);

        ListView list = new ListView(this);
        Ui.styleList(this, list);
        root.addView(list, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        adapter = new BaseAdapter() {
            @Override public int getCount() { return results.size(); }
            @Override public Object getItem(int i) { return results.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convert, ViewGroup parent) {
                return MainActivity.showRow(AddShowActivity.this, convert, results.get(i));
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
                verifyAndApprove(results.get(pos).feedUrl, results.get(pos));
            }
        });

        check.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { checkUrl(); }
        });
        urlField.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int id, KeyEvent e) { checkUrl(); return true; }
        });
        search.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { search(); }
        });
        searchField.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int id, KeyEvent e) { search(); return true; }
        });
    }

    @Override public boolean onNavigateUp() { finish(); return true; }

    private void hideKeyboard() {
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (getCurrentFocus() != null) im.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
    }

    private void checkUrl() {
        String u = urlField.getText().toString().trim();
        if (u.isEmpty()) return;
        hideKeyboard();
        verifyAndApprove(Store.normalize(u), null);
    }

    @SuppressWarnings("deprecation")
    private void verifyAndApprove(final String feedUrl, final Show hint) {
        if (store.isAllowed(feedUrl)) {
            store.setMine(feedUrl, true);
            Ui.toast(this, "That show is already allowed. It's now in My shows.");
            finish();
            return;
        }
        final ProgressDialog pd = ProgressDialog.show(this, null, "Checking feed…", true, false);
        Net.async(new Net.Job<FeedParser.Feed>() {
            @Override public FeedParser.Feed run() throws Exception {
                return FeedParser.parse(Net.get(feedUrl));
            }
        }, new Net.Callback<FeedParser.Feed>() {
            @Override public void done(final FeedParser.Feed f, Exception e) {
                pd.dismiss();
                if (isFinishing()) return;
                if (f == null) {
                    Ui.toast(AddShowActivity.this, "Couldn't read that feed: " + (e == null ? "unknown error" : e.getMessage()));
                    return;
                }
                final String title = !f.title.isEmpty() ? f.title : hint != null ? hint.title : feedUrl;
                final String author = !f.author.isEmpty() ? f.author : hint != null ? hint.author : "";
                final String image = !f.imageUrl.isEmpty() ? f.imageUrl : hint != null ? hint.imageUrl : "";
                String msg = title + (author.isEmpty() ? "" : "\nby " + author)
                        + "\n\n" + f.episodes.size() + " episodes\n\n" + feedUrl
                        + "\n\nApproving lets this show be browsed and played.";
                Ui.confirm(AddShowActivity.this, "Approve this show?", msg, "Approve", new Runnable() {
                    @Override public void run() {
                        store.add(new Show(feedUrl, title, author, image));
                        Ui.toast(AddShowActivity.this, "“" + title + "” is now allowed.");
                        finish();
                    }
                });
            }
        });
    }

    private void search() {
        final String q = searchField.getText().toString().trim();
        if (q.isEmpty()) return;
        hideKeyboard();
        status.setText("Searching…");
        Net.async(new Net.Job<List<Show>>() {
            @Override public List<Show> run() throws Exception {
                String url = "https://itunes.apple.com/search?media=podcast&entity=podcast&limit=30&term="
                        + URLEncoder.encode(q, "UTF-8");
                JSONObject o = new JSONObject(new String(Net.get(url), "UTF-8"));
                JSONArray arr = o.optJSONArray("results");
                List<Show> out = new ArrayList<>();
                if (arr != null) for (int i = 0; i < arr.length(); i++) {
                    JSONObject r = arr.getJSONObject(i);
                    String feed = r.optString("feedUrl", "");
                    if (feed.isEmpty()) continue;
                    out.add(new Show(feed, r.optString("collectionName"), r.optString("artistName"),
                            r.optString("artworkUrl100")));
                }
                return out;
            }
        }, new Net.Callback<List<Show>>() {
            @Override public void done(List<Show> r, Exception e) {
                if (isFinishing()) return;
                results.clear();
                if (r != null) results.addAll(r);
                adapter.notifyDataSetChanged();
                if (e != null) status.setText("Search failed: " + e.getMessage());
                else if (results.isEmpty()) status.setText("No shows found. Try pasting the RSS link instead.");
                else status.setText("Tap a show to review and approve it. Results can't be played until approved.");
            }
        });
    }
}
