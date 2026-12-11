package app.kosherpods;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Up Next queue. DownloadsActivity reuses it for downloaded episodes. */
public class QueueActivity extends Activity implements PlayerService.Listener {
    protected Library lib;
    protected Store store;
    protected final List<Episode> items = new ArrayList<>();
    private BaseAdapter adapter;
    private TextView empty, count;
    private ListView list;
    private MiniPlayer mini;
    private final Handler handler = new Handler();
    private final Runnable poll = new Runnable() {
        @Override public void run() { if (adapter != null) adapter.notifyDataSetChanged(); handler.postDelayed(this, 2000); }
    };

    protected boolean downloadsMode() { return false; }

    protected String heading() { return "Up Next"; }

    protected String emptyText() {
        return "Nothing queued.\n\nOn any episode, press and hold (or long-press OK) and choose “Play next” or “Add to Up Next”.";
    }

    protected List<Episode> load() { return lib.queue(); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        lib = new Library(this);
        store = new Store(this);
        setTitle("");
        getActionBar().setDisplayHomeAsUpEnabled(true);
        getActionBar().setElevation(0);
        LinearLayout root = Ui.vertical(this, 0);
        LinearLayout head = Ui.vertical(this, 0);
        head.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), Ui.dp(this, 8));
        count = Ui.label(this, "");
        head.addView(count);
        head.addView(Ui.heading(this, heading()));
        root.addView(head, Ui.matchWrap());
        empty = Ui.text(this, emptyText(), 15, Ui.SUBTLE, false);
        empty.setGravity(Gravity.CENTER);
        int ep = Ui.dp(this, 28);
        empty.setPadding(ep, ep, ep, ep);
        root.addView(empty, Ui.matchWrap());
        list = new ListView(this);
        Ui.styleList(this, list);
        root.addView(list, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        mini = new MiniPlayer(this);
        root.addView(mini.view, Ui.matchWrap());
        setContentView(root);

        adapter = new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int i) { return items.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convert, ViewGroup parent) { return row(convert, items.get(i), i); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> a, View v, int pos, long id) { play(items.get(pos)); }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> a, View v, int pos, long id) { menu(pos); return true; }
        });
        list.requestFocus();
    }

    private void play(Episode e) {
        Show s = store.find(e.feedUrl);
        if (s == null) { Ui.toast(this, "That show is no longer allowed."); return; }
        if (!downloadsMode()) lib.dequeue(e.audioUrl);
        PlayerService.play(this, s, e);
        startActivity(new Intent(this, PlayerActivity.class));
    }

    protected void menu(final int pos) {
        final Episode e = items.get(pos);
        String[] opts = downloadsMode()
                ? new String[]{"Play", "Add to Up Next", "Delete download"}
                : new String[]{"Play now", "Move up", "Move down", "Move to top", "Remove from Up Next"};
        new AlertDialog.Builder(this).setTitle(e.title).setItems(opts, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                if (downloadsMode()) {
                    if (w == 0) play(e);
                    else if (w == 1) { lib.enqueue(e, false); Ui.toast(QueueActivity.this, "Added to Up Next"); }
                    else Downloads.delete(QueueActivity.this, e.audioUrl);
                } else {
                    if (w == 0) play(e);
                    else if (w == 1) lib.move(pos, pos - 1);
                    else if (w == 2) lib.move(pos, pos + 1);
                    else if (w == 3) lib.move(pos, 0);
                    else lib.dequeue(e.audioUrl);
                }
                refresh();
            }
        }).show();
    }

    /** Keypad: 2 / 8 move the selected item up / down; 0 removes it. */
    @Override public boolean onKeyDown(int code, KeyEvent ev) {
        int pos = list.getSelectedItemPosition();
        if (!downloadsMode() && pos >= 0 && pos < items.size()) {
            if (code == KeyEvent.KEYCODE_2 && pos > 0) { lib.move(pos, pos - 1); refresh(); list.setSelection(pos - 1); return true; }
            if (code == KeyEvent.KEYCODE_8 && pos < items.size() - 1) { lib.move(pos, pos + 1); refresh(); list.setSelection(pos + 1); return true; }
            if (code == KeyEvent.KEYCODE_0) { lib.dequeue(items.get(pos).audioUrl); refresh(); return true; }
        }
        return super.onKeyDown(code, ev);
    }

    private View row(View convert, Episode e, int i) {
        LinearLayout frame;
        ImageView img;
        TextView show, title, meta;
        if (convert instanceof LinearLayout && convert.getTag() instanceof Object[]) {
            frame = (LinearLayout) convert;
            Object[] h = (Object[]) frame.getTag();
            img = (ImageView) h[0]; show = (TextView) h[1]; title = (TextView) h[2]; meta = (TextView) h[3];
        } else {
            LinearLayout card = Ui.card(this, false);
            img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.roundCorners(this, img, 10);
            int size = Ui.dp(this, 48);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.rightMargin = Ui.dp(this, 12);
            card.addView(img, lp);
            LinearLayout t = Ui.vertical(this, 0);
            show = Ui.label(this, "");
            show.setSingleLine(true);
            show.setEllipsize(TextUtils.TruncateAt.END);
            title = Ui.text(this, "", 15, Ui.TEXT, true);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            meta = Ui.text(this, "", 12, Ui.SUBTLE, false);
            t.addView(show);
            t.addView(title);
            t.addView(meta);
            card.addView(t, Ui.weight(1));
            frame = Ui.rowFrame(this, card);
            frame.setTag(new Object[]{img, show, title, meta});
        }
        show.setText((downloadsMode() ? "" : (i + 1) + "  ·  ") + e.showTitle.toUpperCase(java.util.Locale.ROOT));
        title.setText(e.title);
        String m = e.duration;
        String dl = Downloads.label(this, e.audioUrl);
        if (!dl.isEmpty()) m = m.isEmpty() ? dl : m + "  ·  " + dl;
        meta.setText(m);
        ImageLoader.load(this, !e.imageUrl.isEmpty() ? e.imageUrl : e.showImage, img, Ui.dp(this, 48));
        return frame;
    }

    protected void refresh() {
        items.clear();
        for (Episode e : load()) if (store.isAllowed(e.feedUrl)) items.add(e);
        adapter.notifyDataSetChanged();
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        long total = 0;
        for (Episode e : items) total += e.durationMs();
        count.setText(items.size() + (items.size() == 1 ? " EPISODE" : " EPISODES") + (total > 0 ? "  ·  " + Ui.time(total) : ""));
    }

    @Override public void onStateChanged() { refresh(); }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        mini.attach();
        PlayerService.addListener(this);
        handler.post(poll);
    }

    @Override protected void onPause() {
        mini.detach();
        PlayerService.removeListener(this);
        handler.removeCallbacks(poll);
        super.onPause();
    }

    @Override public boolean onCreateOptionsMenu(Menu m) {
        m.add(0, 1, 0, downloadsMode() ? "Delete all downloads" : "Clear Up Next");
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            Ui.confirm(this, downloadsMode() ? "Delete all downloads?" : "Clear Up Next?",
                    downloadsMode() ? "Every downloaded episode will be removed from this phone." : "All queued episodes will be removed.",
                    downloadsMode() ? "Delete" : "Clear", new Runnable() {
                        @Override public void run() {
                            if (downloadsMode()) for (Episode e : new ArrayList<>(items)) Downloads.delete(QueueActivity.this, e.audioUrl);
                            else lib.setQueue(new ArrayList<Episode>());
                            refresh();
                        }
                    });
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override public boolean onNavigateUp() { finish(); return true; }
}
