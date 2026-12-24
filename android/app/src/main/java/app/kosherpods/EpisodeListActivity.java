package app.kosherpods;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Saved, Downloads, History and New episodes. */
public class EpisodeListActivity extends Base {
    static final String SAVED = "saved", DOWNLOADS = "downloads", HISTORY = "history", NEW = "new";
    private String mode;
    private ListView list;
    private Rows.Adapter<Episode> adapter;
    private FrameLayout holder;
    private View empty;
    private TextView count;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        @Override public void run() { adapter.rebind(list); handler.postDelayed(this, 2000); }
    };

    static void open(Activity a, String mode) { a.startActivity(new Intent(a, EpisodeListActivity.class).putExtra("mode", mode)); }

    @Override protected int tab() { return NavBar.LIBRARY; }

    private boolean is(String m) { return m.equals(mode); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        mode = getIntent().getStringExtra("mode");
        if (mode == null) mode = DOWNLOADS;
        String name = is(SAVED) ? "Saved" : is(HISTORY) ? "History" : is(NEW) ? "New episodes" : "Downloads";
        int color = is(SAVED) ? 0xFF8E3B5E : is(HISTORY) ? 0xFF3F4FA3 : is(NEW) ? 0xFF8A5A00 : 0xFF2B7A5B;
        LinearLayout page = Ui.vertical(this);
        page.setBackground(Tint.wash(color, 0.75f));
        page.addView(topBar(name, Ui.iconButton(this, R.drawable.ic_more_vert, "More options", v -> menu())), Ui.matchWrap());
        LinearLayout tools = Ui.horizontal(this);
        tools.setPadding(Ui.edge(this), Ui.dp(this, 4), Ui.edge(this), Ui.dp(this, 8));
        count = Ui.text(this, "", 13, 0xFFD5D9E2, Ui.REGULAR);
        tools.addView(count, Ui.weight(1));
        tools.addView(playAll = Ui.primary(this, "Play all", v -> playAll()));
        page.addView(tools, Ui.matchWrap());
        holder = new FrameLayout(this);
        list = Rows.list(this);
        adapter = new Rows.Adapter<Episode>() {
            @Override View row(View convert, Episode e, int pos) { return Rows.episode(EpisodeListActivity.this, convert, e, true, null, () -> refresh()); }
            @Override String id(Episode e) { return e.audioUrl; }
        };
        list.setAdapter(adapter);
        holder.addView(list);
        page.addView(holder, Ui.fill());
        frame(page, true, !Ui.compact(this));
        refresh();
        list.requestFocus();
    }

    private View playAll;

    private List<Episode> load() {
        List<Episode> in = is(SAVED) ? lib.saved() : is(HISTORY) ? lib.history() : is(NEW) ? lib.latest() : lib.downloads(), out = new ArrayList<>();
        for (Episode e : in) {
            if (!store.isAllowed(e.feedUrl)) continue;
            if (is(NEW) && !store.isMine(e.feedUrl)) continue;
            // drop records whose file and download are both gone
            if (is(DOWNLOADS) && Downloads.state(this, e.audioUrl) == Downloads.NONE) { lib.removeDownload(e.audioUrl); continue; }
            out.add(e);
        }
        return out;
    }

    private void refresh() {
        List<Episode> l = load();
        boolean same = l.size() == adapter.items.size();
        for (int i = 0; same && i < l.size(); i++) same = l.get(i).audioUrl.equals(adapter.items.get(i).audioUrl);
        if (same) adapter.rebind(list); else adapter.set(l);
        long total = 0, bytes = 0;
        for (Episode e : l) { total += e.durationMs(); if (is(DOWNLOADS)) bytes += Downloads.file(this, e.audioUrl).length(); }
        count.setText(l.isEmpty() ? "" : Ui.count(l.size(), "episode") + (is(DOWNLOADS) && bytes > 0 ? " \u00b7 " + (bytes / 1048576) + " MB" : total > 0 && !is(HISTORY) ? " \u00b7 " + Ui.length(total) : ""));
        playAll.setVisibility(l.isEmpty() || is(HISTORY) ? View.GONE : View.VISIBLE);
        if (empty != null) { holder.removeView(empty); empty = null; }
        if (l.isEmpty()) {
            boolean dl = is(DOWNLOADS);
            empty = Ui.message(this, is(SAVED) ? R.drawable.ic_favorite : is(HISTORY) ? R.drawable.ic_history : dl ? R.drawable.ic_download : R.drawable.ic_podcasts,
                    is(SAVED) ? "Nothing saved yet" : is(HISTORY) ? "Nothing played yet" : dl ? "No downloads yet" : "Nothing new",
                    is(SAVED) ? "Tap the heart while an episode plays to keep it here." : is(HISTORY) ? "Episodes you play are listed here."
                            : dl ? "Downloaded episodes play without internet. Choose Download on any episode." : "New episodes from the shows you follow appear here.",
                    "Find something to play", v -> goTab(NavBar.BROWSE, false));
            holder.addView(empty);
        }
    }

    /** Plays the first unfinished episode and queues the rest. */
    private void playAll() {
        List<Episode> l = new ArrayList<>();
        for (Episode e : adapter.items) if (!store.played(e.audioUrl) && l.size() < 50) l.add(e);
        if (l.isEmpty()) l.addAll(adapter.items);
        final List<Episode> before = lib.queue();
        for (int i = l.size() - 1; i > 0; i--) lib.enqueue(l.get(i), true);
        Rows.play(this, l.get(0));
        if (l.size() > 1) Ui.snack(this, Ui.count(l.size() - 1, "episode") + " added to Up Next", "Undo", () -> lib.setQueue(before));
    }

    @Override protected void menu() {
        Sheet s = new Sheet(this).title(is(SAVED) ? "Saved" : is(HISTORY) ? "History" : is(NEW) ? "New episodes" : "Downloads");
        if (is(NEW)) s.row(R.drawable.ic_sync, "Check for new episodes", () -> { Ui.toast(this, "Checking your shows\u2026"); Feeds.refresh(this, this::refresh); })
                .row(R.drawable.ic_done_all, "Mark all as played", () -> { for (Episode e : adapter.items) store.setPlayed(e.audioUrl, true); refresh(); });
        else if (is(HISTORY)) s.row(R.drawable.ic_delete, "Clear history", () -> Ui.confirm(this, "Clear history?", "Your place in each episode is kept.", "Clear", () -> { lib.clearHistory(); refresh(); }));
        else if (is(DOWNLOADS)) s.row(R.drawable.ic_delete, "Delete all downloads", () -> Ui.confirm(this, "Delete all downloads?", "Every downloaded episode will be removed from this phone.", "Delete",
                () -> { for (Episode e : new ArrayList<>(adapter.items)) Downloads.delete(this, e.audioUrl); refresh(); }));
        else s.row(R.drawable.ic_download, "Download all", () -> { for (Episode e : adapter.items) Downloads.start(this, e); refresh(); });
        s.show();
    }

    @Override public void onStateChanged() { refresh(); }

    @Override protected void onResume() { super.onResume(); refresh(); handler.post(poll); }

    @Override protected void onPause() { handler.removeCallbacks(poll); super.onPause(); }
}
