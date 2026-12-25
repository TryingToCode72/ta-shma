package app.kosherpods;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** One episode: artwork, buttons and the complete notes. */
public class EpisodeActivity extends Base {
    private static Episode passed;
    private Episode e;
    private LinearLayout head, notes;
    private TextView play, meta, title;
    private ImageView queue, download, save;
    private Ui.Bar bar;

    static void open(Activity a, Episode e) {
        passed = e;
        a.startActivity(new Intent(a, EpisodeActivity.class).putExtra("episode", e.brief().toJson().toString()));
    }

    private ScrollView sc;

    /** At the top the keypad starts on Play, not on the show's name above it. */
    @Override protected View home() { return sc == null || play == null ? null : sc.getScrollY() < Ui.dp(this, 40) ? play : super.home(); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { e = Episode.fromJson(new org.json.JSONObject(getIntent().getStringExtra("episode"))); } catch (Exception ex) { finish(); return; }
        if (passed != null && passed.audioUrl.equals(e.audioUrl)) e = passed;       // spares looking up the notes again
        final Show show = store.find(e.feedUrl);
        if (show == null) { finish(); return; }
        boolean small = Ui.compact(this);
        LinearLayout page = Ui.vertical(this);
        LinearLayout bar0;
        page.addView(bar0 = topBar(e.title, Ui.iconButton(this, R.drawable.ic_share, "Share", v -> Menus.share(this, e, 0)),
                Ui.iconButton(this, R.drawable.ic_more_vert, "More options", v -> menu())), Ui.matchWrap());
        sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        sc.setFocusable(false);
        LinearLayout box = Ui.vertical(this);
        box.setPadding(0, 0, 0, Ui.dp(this, 24));
        sc.addView(box);
        head = Ui.vertical(this);
        final View barTitle = bar0.getChildAt(1);            // comes in once the title below has scrolled away
        barTitle.setAlpha(0);
        sc.setOnScrollChangeListener((v, x, y, ox, oy) -> barTitle.setAlpha(Math.max(0f, Math.min(1f, (y - title.getBottom()) / (float) Ui.dp(this, 24) + 1))));

        LinearLayout row = Ui.horizontal(this);
        row.setGravity(android.view.Gravity.TOP);
        ImageView art = Ui.art(this, small ? 72 : 96, 8);
        row.addView(art);
        LinearLayout t = Ui.vertical(this);
        title = Ui.lines(Ui.text(this, e.title, small ? 17 : 20, Ui.TEXT, Ui.BOLD), 4);
        Ui.fit(title, small ? 17 : 20, small ? 16 : 18);
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        t.addView(title);
        TextView by = Ui.lines(Ui.text(this, show.name(), 14, 0xFFE4E7ED, Ui.MEDIUM), 1);
        by.setGravity(android.view.Gravity.TOP);
        by.setPadding(0, Ui.dp(this, 5), 0, 0);
        by.setMinHeight(Ui.touch(this, 44));
        Ui.asButton(Ui.tap(by, 6, v -> Rows.open(this, show)));
        t.addView(by, Ui.wrap());
        row.addView(t, Ui.margins(this, Ui.weight(1), 14, 0, 0, 0));
        head.addView(row, Ui.margins(this, Ui.matchWrap(), small ? 14 : 16, 0, small ? 14 : 16, 0));
        meta = Ui.text(this, "", 13, 0xFFD5D9E2, Ui.REGULAR);
        head.addView(meta, Ui.margins(this, Ui.matchWrap(), small ? 14 : 16, small ? 0 : 4, small ? 14 : 16, 0));
        bar = new Ui.Bar(this);
        bar.fill = Ui.HEARD;
        head.addView(bar, Ui.margins(this, new LinearLayout.LayoutParams(-1, Ui.dp(this, 3)), small ? 14 : 16, 8, small ? 14 : 16, 0));

        LinearLayout buttons = Ui.horizontal(this);
        play = Ui.primary(this, "Play", v -> { if (Rows.isCurrent(e)) Rows.toggle(this); else Rows.play(this, e); });
        if (Ui.compact(this)) { play.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0); Ui.cap(play, 1.1f); }          // so that "Resume" fits beside the three buttons
        buttons.addView(play, Ui.margins(this, Ui.weight(1), 0, 0, 6, 0));
        queue = Ui.iconButton(this, R.drawable.ic_playlist_add, "", v -> { Menus.toggleQueue(this, e); update(); });
        download = Ui.iconButton(this, R.drawable.ic_download, "", v -> { Menus.toggleDownload(this, e); update(); });
        save = Ui.iconButton(this, R.drawable.ic_favorite, "", v -> { Menus.toggleSaved(this, e); update(); });
        buttons.addView(queue);
        buttons.addView(download);
        buttons.addView(save);
        head.addView(buttons, Ui.margins(this, Ui.matchWrap(), small ? 14 : 16, 12, small ? 6 : 8, 12));
        box.addView(head, Ui.matchWrap());
        box.addView(marks = Ui.vertical(this), Ui.matchWrap());
        notes = Ui.vertical(this);
        box.addView(notes, Ui.matchWrap());
        page.addView(sc, Ui.fill());
        frame(page, true, !small);
        ImageLoader.load(this, e.art(), e.showTitle, art, Ui.dp(this, 96), (c, bmp) -> page.setBackground(Tint.header(c, 0.8f, Ui.dp(this, 340))));
        update();
        if (e.cut) {
            notes.addView(Rows.skeleton(this, 3, false));
            Net.async(() -> Notes.full(this, e), (x, err) -> { if (!isDestroyed()) fillNotes(); });
        } else fillNotes();
        play.post(() -> play.requestFocus());
    }

    private LinearLayout marks;

    /** Chapters, so a part can be chosen before anything plays. */
    private void fillChapters() {
        final String file = e.chaptersUrl, words = e.description;
        final android.content.Context app = getApplicationContext();
        Net.async(() -> { List<PlayerService.Chapter> l = PlayerService.notesChapters(words); return l.isEmpty() && !file.isEmpty() ? PlayerService.fileChapters(app, file) : l; }, (l, err) -> {
            if (l == null || l.isEmpty() || isDestroyed() || marks.getChildCount() > 0) return;
            marks.addView(Shelf.header(this, "Chapters", null, null));
            chapters(l, Math.min(l.size(), l.size() <= 7 ? 7 : 5));
            marks.addView(Shelf.header(this, "Notes", null, null), Shelf.gapAbove(this));
        });
    }

    private void chapters(final List<PlayerService.Chapter> l, int n) {
        for (int i = 0; i < n; i++) {
            final PlayerService.Chapter c = l.get(i);
            marks.addView(PlayerActivity.chapterRow(this, c, v -> Notes.jump(this, e, c.startMs)));
        }
        if (n == l.size()) return;
        TextView all = Ui.textButton(this, "All " + l.size() + " chapters", v -> {
            marks.removeViews(1, marks.getChildCount() - 1);
            chapters(l, l.size());
            marks.addView(Shelf.header(this, "Notes", null, null), Shelf.gapAbove(this));
            View next = marks.getChildAt(n + 1);
            if (!next.isInTouchMode()) next.requestFocus();
        });
        marks.addView(all, Ui.wrap());
    }

    private void fillNotes() {
        fillChapters();
        Notes.fill(this, notes, e);
        if (notes.getChildCount() > 0) return;
        TextView t = Ui.text(this, "This episode has no notes.", 15, Ui.SUBTLE, Ui.REGULAR);
        t.setPadding(Ui.edge(this), 0, Ui.edge(this), 0);
        notes.addView(t);
    }

    private void update() {
        boolean cur = Rows.isPlaying(e), queued = lib.inQueue(e.audioUrl), saved = lib.isSaved(e.audioUrl);
        play.setContentDescription(cur ? "Pause" : store.position(e.audioUrl) > 0 && !store.played(e.audioUrl) ? "Resume" : "Play");
        play.setText(Ui.withIcon(play, cur ? R.drawable.ic_pause_fill : R.drawable.ic_play_arrow_fill, cur ? "Pause" : store.position(e.audioUrl) > 0 && !store.played(e.audioUrl) ? "Resume" : "Play"));
        int dl = Downloads.state(this, e.audioUrl);
        boolean busy = dl == Downloads.RUNNING || dl == Downloads.QUEUED;
        String m = Rows.meta(this, store, e, true);
        meta.setText(busy || dl == Downloads.FAILED ? Downloads.label(this, e.audioUrl) + " \u00b7 " + m : m);
        float f = store.played(e.audioUrl) ? 0 : Rows.heard(store, e);
        bar.setVisibility(f > 0.004f ? View.VISIBLE : View.GONE);
        bar.set(f);
        Ui.setIcon(queue, queued ? R.drawable.ic_playlist_add_check : R.drawable.ic_playlist_add, queued ? Ui.ACCENT : Ui.TEXT, queued ? "Remove from Up Next" : "Add to Up Next");
        Ui.setIcon(download, dl == Downloads.DONE ? R.drawable.ic_arrow_circle_down_fill : busy ? R.drawable.ic_downloading : R.drawable.ic_download,
                dl == Downloads.DONE ? Ui.GREEN : busy ? Ui.ACCENT : Ui.TEXT, dl == Downloads.DONE ? "Delete download" : busy ? "Cancel download" : "Download");
        Ui.setIcon(save, saved ? R.drawable.ic_favorite_fill : R.drawable.ic_favorite, saved ? Ui.ACCENT : Ui.TEXT, saved ? "Remove from Saved" : "Save episode");
    }

    @Override protected boolean stillAllowed() { return e == null || store.isAllowed(e.feedUrl); }

    @Override protected void menu() { Menus.episode(this, e, this::update); }

    @Override public void onStateChanged() { if (save != null) update(); }

    @Override protected void onDownloads() { update(); }

    @Override protected void onResume() {
        super.onResume();
        if (save == null) return;
        if (!store.isAllowed(e.feedUrl)) finish(); else update();
    }
}
