package app.kosherpods;

import android.os.Bundle;
import android.view.View;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;

/** The listener's own lists of episodes. */
public class PlaylistsActivity extends Base {
    static final int COLOR = 0xFF7A4BA8;
    private LinearLayout box;

    @Override protected int tab() { return NavBar.LIBRARY; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout page = Ui.vertical(this);
        page.setBackground(Tint.header(COLOR, 0.6f, Ui.dp(this, 230)));
        page.addView(topBar("Playlists", Ui.iconButton(this, R.drawable.ic_add, "New playlist", v -> create())), Ui.matchWrap());
        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        sc.setFocusable(false);
        box = Ui.vertical(this);
        box.setPadding(0, 0, 0, Ui.dp(this, 24));
        sc.addView(box);
        page.addView(sc, Ui.fill());
        frame(page, true, !Ui.compact(this));
    }

    @Override protected void onResume() { super.onResume(); fill(); }

    private void create() { Ui.ask(this, "New playlist", "Name", "", "Create", name -> { lib.newPlaylist(name); fill(); }); }

    @Override protected void menu() { create(); }

    private void fill() {
        View had = box.getFocusedChild();
        final int focus = had == null ? 0 : box.indexOfChild(had);
        box.removeAllViews();
        for (final String[] l : lib.playlists()) {
            List<Episode> eps = new ArrayList<>();
            long total = 0;
            for (Episode e : lib.playlist(l[0])) if (store.isAllowed(e.feedUrl)) { eps.add(e); total += e.durationMs(); }
            LinearLayout r = Ui.horizontal(this);
            r.setPadding(Ui.edge(this), Ui.dp(this, 7), Ui.dp(this, 6), Ui.dp(this, 7));
            r.addView(cover(eps));
            LinearLayout t = Ui.vertical(this);
            t.addView(Ui.lines(Ui.text(this, l[1], 16, Ui.TEXT, Ui.MEDIUM), 1));
            String m = eps.isEmpty() ? "Empty" : Ui.count(eps.size(), "episode") + (total > 0 ? " \u00b7 " + Ui.length(total) : "");
            t.addView(Ui.lines(Ui.text(this, m, 13, Ui.SUBTLE, Ui.REGULAR), 1), Ui.margins(this, Ui.matchWrap(), 0, 4, 0, 0));
            r.addView(t, Ui.margins(this, Ui.weight(1), 12, 0, 4, 0));
            ImageView more = Ui.iconButton(this, R.drawable.ic_more_vert, "More options for " + l[1], 44, 22, Ui.SUBTLE, v -> options(this, l, this::fill));
            more.setFocusable(false);
            r.addView(more);
            Ui.asButton(Ui.tap(r, 10, v -> EpisodeListActivity.open(this, EpisodeListActivity.PLAYLIST + l[0])));
            Ui.rowFocus(r);
            r.setOnLongClickListener(v -> { options(this, l, this::fill); return true; });
            r.setContentDescription(l[1] + ", " + m);
            box.addView(r, Ui.matchWrap());
        }
        if (box.getChildCount() == 0) box.addView(Ui.message(this, R.drawable.ic_library_music, "No playlists yet",
                "Put episodes together for Erev Shabbos, a masechta or a long drive. Choose \u201cAdd to playlist\u201d on any episode.", "New playlist", v -> create()));
        box.post(() -> { if (box.isInTouchMode()) return; View v = box.getChildAt(Math.min(focus, box.getChildCount() - 1)); if (v != null) v.requestFocus(); });
    }

    /** The first four covers, as on Spotify. */
    private View cover(List<Episode> eps) {
        List<Episode> four = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Episode e : eps) if (four.size() < 4 && seen.add(e.art())) four.add(e);
        int size = Ui.dp(this, 56);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        if (four.isEmpty()) {
            ImageView i = Ui.icon(this, R.drawable.ic_library_music, 56, 0xFFFFFFFF);
            int p = Ui.dp(this, 15);
            i.setPadding(p, p, p, p);
            i.setBackground(Ui.round(this, COLOR, 6));
            i.setLayoutParams(lp);
            return i;
        }
        GridLayout g = new GridLayout(this);
        boolean one = four.size() < 4;
        g.setColumnCount(one ? 1 : 2);
        for (int i = 0; i < (one ? 1 : 4); i++) {
            ImageView art = Ui.art(this, 56, 0);
            int s = one ? size : size / 2;
            ImageLoader.load(this, four.get(i).art(), four.get(i).showTitle, art, s);
            GridLayout.LayoutParams gl = new GridLayout.LayoutParams();
            gl.width = gl.height = s;
            g.addView(art, gl);
        }
        Ui.roundCorners(this, g, 6);
        g.setLayoutParams(lp);
        return g;
    }

    static void options(final android.app.Activity a, final String[] l, final Runnable changed) {
        final Library lib = new Library(a);
        new Sheet(a).title(l[1])
                .row(R.drawable.ic_description, "Rename", () -> Ui.ask(a, "Rename playlist", "Name", l[1], "Save", name -> { lib.renamePlaylist(l[0], name); changed.run(); }))
                .row(R.drawable.ic_delete, "Delete playlist", () -> {
                    final List<Episode> had = lib.playlist(l[0]);
                    lib.deletePlaylist(l[0]);
                    changed.run();
                    Ui.snack(a, "Deleted " + l[1], "Undo", () -> { lib.restorePlaylist(l, had); changed.run(); });
                }).show();
    }
}
