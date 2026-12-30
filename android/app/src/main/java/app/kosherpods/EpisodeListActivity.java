package app.kosherpods;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Saved, Downloads, History and New episodes. */
public class EpisodeListActivity extends Base {
    static final String SAVED = "saved", DOWNLOADS = "downloads", HISTORY = "history", STARTED = "started", NEW = "new", PLAYLIST = "playlist:";
    private String mode;
    private ListView list;
    private Rows.Adapter<Object> adapter;
    private FrameLayout holder;
    private View empty;
    private TextView count;
    private List<Episode> episodes = new ArrayList<>();

    static void open(Activity a, String mode) { a.startActivity(new Intent(a, EpisodeListActivity.class).putExtra("mode", mode)); }

    /** Playing from a playlist carries on down the list. */
    private void playFrom(Episode e) {
        int i = episodes.indexOf(e);
        if (Rows.isCurrent(e) || playlist() == null || i < 0) { Rows.playOrOpen(this, e); return; }
        List<Episode> rest = episodes.subList(i + 1, Math.min(episodes.size(), i + 31));
        final List<Episode> before = lib.queue();
        lib.enqueueAll(rest, true);
        Rows.play(this, e);
        if (!rest.isEmpty()) Ui.snack(this, Ui.count(rest.size(), "episode") + " follow in Up Next", "Undo", lib.undoer(before));
    }

    @Override protected int tab() { return NavBar.LIBRARY; }

    private boolean is(String m) { return m.equals(mode); }

    private String playlist() { return mode.startsWith(PLAYLIST) ? mode.substring(PLAYLIST.length()) : null; }

    private boolean everything;          // New episodes: played ones too

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        mode = getIntent().getStringExtra("mode");
        if (mode == null) mode = DOWNLOADS;
        if (playlist() != null && lib.playlistName(playlist()) == null) { finish(); return; }
        String name = playlist() != null ? lib.playlistName(playlist()) : is(SAVED) ? "Saved" : is(HISTORY) ? "History" : is(STARTED) ? "Continue listening" : is(NEW) ? "New episodes" : "Downloads";
        int color = playlist() != null ? PlaylistsActivity.COLOR : is(SAVED) ? 0xFF8E3B5E : is(HISTORY) || is(STARTED) ? 0xFF3F4FA3 : is(NEW) ? 0xFFA8641A : 0xFF2B7A5B;
        LinearLayout page = Ui.vertical(this);
        page.setBackground(Tint.header(color, 0.6f, Ui.dp(this, 230)));
        page.addView(topBar(name, Ui.iconButton(this, R.drawable.ic_more_vert, "More options", v -> menu())), Ui.matchWrap());
        LinearLayout tools = Ui.horizontal(this);
        tools.setPadding(Ui.edge(this), 0, Ui.edge(this), Ui.dp(this, Ui.compact(this) ? 4 : 10));
        count = Ui.text(this, "", 13, 0xFFD5D9E2, Ui.REGULAR);
        tools.addView(count, Ui.weight(1));
        tools.addView(playAll = Ui.smallPrimary(this, R.drawable.ic_play_arrow_fill, "Play all", v -> playAll()));
        page.addView(tools, Ui.matchWrap());
        if (is(NEW)) {
            LinearLayout strip = Ui.compact(this) ? Shelf.stripBeside(this, tools) : Shelf.strip(this, page);
            if (Ui.compact(this)) {                       // one line for the chips and the button
                count.setVisibility(View.GONE);
                tools.removeView(playAll);
                tools.addView(playAll);
                tools.setPadding(0, 0, Ui.edge(this), Ui.dp(this, 4));
            }
            final TextView[] c = new TextView[2];
            for (int i = 0; i < 2; i++) {
                final int n = i;
                c[i] = Ui.chip(this, i == 0 ? "Unplayed" : "All", i == 0, v -> { everything = n == 1; Ui.setChip(c[0], n == 0); Ui.setChip(c[1], n == 1); refresh(); });
                strip.addView(c[i], Ui.margins(this, Ui.wrap(), i == 0 ? 6 : 8, 0, 0, 4));
            }
        }
        holder = new FrameLayout(this);
        list = Rows.list(this);
        adapter = new Rows.Adapter<Object>() {
            @Override View row(View convert, Object o, int pos) {
                if (o instanceof Episode) {
                    View v = Rows.episode(EpisodeListActivity.this, convert, (Episode) o, true, is(HISTORY) || is(NEW) ? Rows.meta(EpisodeListActivity.this, store, (Episode) o, false) : null, () -> refresh());        // the day is in the heading
                    v.setOnClickListener(x -> playFrom((Episode) o));
                    if (playlist() != null) {
                        v.setOnLongClickListener(x -> { rowOptions((Episode) o); return true; });
                        ((Rows.Holder) v.getTag()).more.setOnClickListener(x -> rowOptions((Episode) o));
                    }
                    return v;
                }
                TextView t = Ui.section(EpisodeListActivity.this, (String) o);          // a day in History
                t.setPadding(Ui.edge(EpisodeListActivity.this), Ui.dp(EpisodeListActivity.this, pos == 0 ? 10 : 16), 0, Ui.dp(EpisodeListActivity.this, 4));
                return t;
            }
            @Override String id(Object o) { return o instanceof Episode ? ((Episode) o).audioUrl : (String) o; }

        };
        list.setAdapter(adapter);
        holder.addView(list);
        page.addView(holder, Ui.fill());
        frame(page, true, !Ui.compact(this));
        refresh();
        list.requestFocus();
    }

    private TextView playAll;

    private List<Episode> load() {
        List<Episode> in = is(SAVED) ? lib.saved() : is(HISTORY) ? lib.history() : is(STARTED) ? HomeTab.unfinished(store, lib, 200) : playlist() != null ? lib.playlist(playlist()) : is(NEW) ? lib.latest() : lib.downloads(), out = new ArrayList<>();
        for (Episode e : in) {
            if (!store.isAllowed(e.feedUrl)) continue;
            if (is(NEW) && (!store.isMine(e.feedUrl) || !everything && store.played(e.audioUrl))) continue;
            // drop records whose file and download are both gone
            if (is(DOWNLOADS) && Downloads.state(this, e.audioUrl) == Downloads.NONE) { lib.removeDownload(e.audioUrl); continue; }
            out.add(e);
        }
        if (is(SAVED) && lib.savedSort() == 1) java.util.Collections.sort(out, (x, y) -> Long.compare(y.pubMillis, x.pubMillis));
        if (is(SAVED) && lib.savedSort() == 2) java.util.Collections.sort(out, (x, y) -> x.showTitle.compareToIgnoreCase(y.showTitle));
        return out;
    }

    private void refresh() {
        List<Episode> l = load();
        episodes = l;
        List<Object> rows = new ArrayList<>();
        String day = null;
        for (Episode e : l) {
            if (is(HISTORY) || is(NEW)) {
                long at = is(NEW) ? e.pubMillis : e.heardAt;
                String d = at > 0 ? Ui.day(this, at) : "Earlier";
                if (!d.equals(day)) rows.add(day = d);
            }
            rows.add(e);
        }
        boolean same = rows.size() == adapter.items.size();
        for (int i = 0; same && i < rows.size(); i++) same = adapter.id(rows.get(i)).equals(adapter.id(adapter.items.get(i)));
        if (same) adapter.rebind(list); else adapter.set(rows);
        long total = 0, bytes = 0;
        for (Episode e : l) { total += e.durationMs(); if (is(DOWNLOADS)) bytes += Downloads.size(this, e.audioUrl); }
        count.setText(l.isEmpty() ? "" : Ui.count(l.size(), "episode") + (is(DOWNLOADS) && bytes > 0 ? " \u00b7 " + size(bytes) + (Ui.tiny(this) ? "" : " \u00b7 ") + (Ui.tiny(this) ? "" : size(getFilesDir().getUsableSpace()) + "\u00a0free") : total > 0 && !is(HISTORY) ? " \u00b7 " + Ui.length(total) : ""));
        ((View) count.getParent()).setVisibility(is(HISTORY) ? View.GONE : View.VISIBLE);
        boolean had = list.hasFocus() || playAll.isFocused();
        playAll.setVisibility(l.isEmpty() || is(HISTORY) || is(STARTED) ? View.GONE : View.VISIBLE);
        list.setFocusable(!l.isEmpty());                 // with nothing in it, it would take the highlight and show none
        if (l.isEmpty() && empty != null) return;        // building it again would throw the highlight off its button
        if (empty != null) { had |= empty.hasFocus(); holder.removeView(empty); empty = null; if (had) list.requestFocus(); }
        if (l.isEmpty()) {
            boolean dl = is(DOWNLOADS);
            empty = Ui.message(this, is(SAVED) ? R.drawable.ic_favorite : is(HISTORY) ? R.drawable.ic_history : dl ? R.drawable.ic_download : R.drawable.ic_podcasts,
                    playlist() != null ? "This playlist is empty" : is(SAVED) ? "Nothing saved yet" : is(HISTORY) ? "Nothing played yet" : is(STARTED) ? "Nothing half finished" : dl ? "No downloads yet" : "All caught up",
                    playlist() != null ? "Choose \u201cAdd to playlist\u201d on any episode." : is(SAVED) ? "Tap the heart while an episode plays to keep it here." : is(HISTORY) ? "Episodes you play are listed here." : is(STARTED) ? "Episodes you start and don't finish wait here."
                            : dl ? "Downloaded episodes play without internet. Choose Download on any episode." : "New episodes from the shows you follow appear here.",
                    "Find something to play", v -> goTab(NavBar.BROWSE, false));
            holder.addView(empty);
            final View e = empty;
            final boolean take = had;
            holder.post(() -> { if (!holder.isInTouchMode() && e == empty && (take || getCurrentFocus() == null)) e.requestFocus(View.FOCUS_DOWN); });
        }
    }

    /** Plays the first unfinished episode and queues the rest. */
    private void playAll() {
        List<Episode> l = new ArrayList<>();
        for (Episode e : episodes) if (!store.played(e.audioUrl) && l.size() < 50) l.add(e);
        if (l.isEmpty()) l.addAll(episodes);
        final List<Episode> before = lib.queue();
        lib.enqueueAll(l.subList(1, l.size()), true);
        Rows.play(this, l.get(0));
        if (l.size() > 1) Ui.snack(this, Ui.count(l.size() - 1, "episode") + " added to Up Next", "Undo", lib.undoer(before));
    }

    @Override protected void menu() {
        final String pl = playlist();
        if (pl != null) {
            new Sheet(this).title(lib.playlistName(pl)).row(R.drawable.ic_download, "Download all", this::downloadAll)
                    .row(R.drawable.ic_more_horiz, "Rename or delete", () -> PlaylistsActivity.options(this, new String[]{pl, lib.playlistName(pl)}, () -> { if (lib.playlistName(pl) == null) finish(); else recreate(); })).show();
            return;
        }
        Sheet s = new Sheet(this).title(is(SAVED) ? "Saved" : is(HISTORY) ? "History" : is(STARTED) ? "Continue listening" : is(NEW) ? "New episodes" : "Downloads");
        if (is(STARTED)) s.row(R.drawable.ic_done_all, "Mark all as played", () -> {
            List<Episode> begun = new ArrayList<>();         // not the next parts, which weren't started, nor what is on now
            for (Episode e : episodes) if (!e.next && !Rows.isCurrent(e)) begun.add(e);
            final List<Episode> marked = store.setAllPlayed(begun, true);
            final Runnable back = Downloads.played(this, marked);
            refresh();
            Ui.snack(this, Ui.count(marked.size(), "episode") + " marked as played", "Undo", () -> { store.setAllPlayed(marked, false); back.run(); refresh(); });
        });
        else if (is(NEW)) s.row(R.drawable.ic_sync, "Check for new episodes", () -> { Ui.toast(this, "Checking your shows\u2026"); Feeds.refresh(this, this::refresh); })
                .row(R.drawable.ic_done_all, "Mark all as played", () -> {
                    final List<Episode> marked = store.setAllPlayed(episodes, true);
                    final Runnable back = Downloads.played(this, marked);
                    refresh();
                    Ui.snack(this, Ui.count(marked.size(), "episode") + " marked as played", "Undo", () -> { store.setAllPlayed(marked, false); back.run(); refresh(); });
                });
        else if (is(HISTORY)) s.row(R.drawable.ic_bar_chart, "Your listening", () -> startActivity(new Intent(this, StatsActivity.class))).row(R.drawable.ic_delete, "Clear history", () -> Ui.confirm(this, "Clear history?", "Your place in each episode is kept.", "Clear", () -> { lib.clearHistory(); refresh(); }));
        else if (is(DOWNLOADS)) s.row(R.drawable.ic_delete, "Delete all downloads", () -> Ui.confirm(this, "Delete all downloads?", "Every downloaded episode will be removed from this phone.", "Delete",
                () -> { Downloads.deleteAll(this, episodes); refresh(); }));
        else {
            final String[] sorts = {"Recently saved", "Newest episode", "By show"};
            s.row(R.drawable.ic_sort, "Sort", sorts[lib.savedSort()], false, () -> {
                Sheet k = new Sheet(this).title("Sort saved episodes");
                for (int i = 0; i < 3; i++) { final int n = i; k.row(0, sorts[i], null, lib.savedSort() == i, () -> { lib.setSavedSort(n); refresh(); }); }
                k.show();
            });
            s.row(R.drawable.ic_download, "Download all", this::downloadAll);
            s.row(R.drawable.ic_downloading, "Download when I save", lib.downloadSaved() ? "On" : "Off", false, () -> { lib.setDownloadSaved(!lib.downloadSaved()); Ui.toast(this, lib.downloadSaved() ? "Saved episodes will download by themselves" : "Off"); });
        }
        s.show();
    }

    /** For one episode of a playlist: its place in it comes first. */
    private void rowOptions(final Episode e) {
        final int p = episodes.indexOf(e);
        if (p < 0) { Menus.episode(this, e, this::refresh); return; }
        Sheet s = new Sheet(this).header(e.art(), e.title, e.showTitle).numbered(1).row(R.drawable.ic_play_arrow_fill, "Play from here", () -> playFrom(e));
        if (p > 0) s.numbered(2).row(R.drawable.ic_vertical_align_top, "Move to top", () -> move(p, 0));
        if (p > 0) s.numbered(4).row(R.drawable.ic_keyboard_arrow_up, "Move up", () -> move(p, p - 1));
        if (p < episodes.size() - 1) s.numbered(6).row(R.drawable.ic_keyboard_arrow_down, "Move down", () -> move(p, p + 1));
        s.numbered(7).row(R.drawable.ic_remove, "Take out of the playlist", () -> takeOut(e))
                .numbered(9).row(R.drawable.ic_more_horiz, "More", () -> Menus.episode(this, e, this::refresh)).show();
    }

    private void move(int from, int to) {
        final String pl = playlist();
        if (from >= episodes.size() || to >= episodes.size()) return;           // it changed while the menu was open
        final List<Episode> before = lib.playlist(pl);
        List<Episode> l = new ArrayList<>(episodes);
        l.add(to, l.remove(from));
        for (Episode e : lib.playlist(pl)) if (!store.isAllowed(e.feedUrl)) l.add(e);
        lib.setPlaylist(pl, l);
        refresh();
        list.announceForAccessibility("Moved to " + (to + 1) + " of " + episodes.size());
        Ui.follow(list, to);
        Ui.snack(this, "Moved", "Undo", () -> { lib.setPlaylist(pl, before); refresh(); });
        if (!list.isInTouchMode()) list.post(() -> { View v = list.getChildAt(to - list.getFirstVisiblePosition()); if (v != null) v.requestFocus(); });
    }

    private void downloadAll() { Downloads.startAll(this, episodes, (n, e) -> { if (isFinishing()) return; refresh(); Ui.toast(this, "Downloading " + Ui.count(n == null ? 0 : n, "episode")); }); }

    private void takeOut(Episode e) {
        final String pl = playlist();
        final List<Episode> before = lib.playlist(pl), l = lib.playlist(pl);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).audioUrl.equals(e.audioUrl)) l.remove(i);
        lib.setPlaylist(pl, l);
        refresh();
        Ui.snack(this, "Taken out of the playlist", "Undo", () -> { lib.setPlaylist(pl, before); refresh(); });
    }

    @Override public void onStateChanged() { if (adapter != null) refresh(); }

    @Override protected void onResume() { super.onResume(); if (adapter != null) refresh(); }

    @Override protected void onDownloads() { if (adapter != null) refresh(); }

    private static String size(long b) { return b >= 1L << 30 ? String.format(java.util.Locale.US, "%.1f\u00a0GB", b / (double) (1L << 30)) : (b >> 20) + "\u00a0MB"; }

    /** Keypad: 7 takes the highlighted episode out of the list. */
    @Override public boolean onKeyDown(int code, android.view.KeyEvent ev) {
        View v = code == android.view.KeyEvent.KEYCODE_7 ? list.getFocusedChild() : null;
        int p = v == null ? -1 : list.getPositionForView(v);
        if (p >= 0 && p < adapter.items.size() && adapter.items.get(p) instanceof Episode) {
            final Episode e = (Episode) adapter.items.get(p);
            if (playlist() != null) takeOut(e);
            else if (is(NEW)) {
                Menus.played(this, e, !store.played(e.audioUrl), this::refresh);
            } else if (is(STARTED)) {
                if (Rows.isCurrent(e)) Ui.toast(this, "This one is in the player"); else Menus.drop(this, e, this::refresh);
            } else if (is(DOWNLOADS)) Menus.toggleDownload(this, e);
            else if (is(SAVED)) { lib.setSaved(e, false); Ui.snack(this, "Removed from Saved", "Undo", () -> { lib.setSaved(e, true); refresh(); }); }
            else { final List<Episode> before = lib.history(); lib.removeHistory(e.audioUrl); Ui.snack(this, "Removed from history", "Undo", () -> { lib.setHistory(before); refresh(); }); }
            refresh();
            return true;
        }
        return super.onKeyDown(code, ev);
    }
}
