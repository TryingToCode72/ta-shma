package app.kosherpods;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Horizontal rows of cards for Home, and the tile grids. */
final class Shelf {
    /** Section title; with an action it becomes a button with an arrow. */
    static View header(Activity a, String title, String sub, View.OnClickListener seeAll) {
        LinearLayout h = Ui.horizontal(a);
        h.setPadding(Ui.edge(a), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6));
        LinearLayout t = Ui.vertical(a);
        if (sub != null) t.addView(Ui.lines(Ui.text(a, sub, 12, Ui.SUBTLE, Ui.REGULAR), 1), Ui.margins(a, Ui.matchWrap(), 0, 0, 0, 3));
        t.addView(Ui.section(a, title));
        h.addView(t, Ui.weight(1));
        if (seeAll != null) {
            h.addView(Ui.icon(a, R.drawable.ic_chevron_right, 24, Ui.SUBTLE));
            Ui.asButton(Ui.tap(h, 8, seeAll)).setContentDescription(title + ", see all");
        }
        return h;
    }

    static LinearLayout.LayoutParams gapAbove(Activity a) { return Ui.margins(a, Ui.matchWrap(), 0, Ui.compact(a) ? 14 : 22, 0, 0); }

    static LinearLayout strip(Activity a, LinearLayout into) {
        HorizontalScrollView sc = new HorizontalScrollView(a);
        sc.setHorizontalScrollBarEnabled(false);
        sc.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sc.setFocusable(false);
        sc.setClipToPadding(false);
        LinearLayout row = new LinearLayout(a);
        row.setPadding(Ui.edge(a) - Ui.dp(a, 6), 0, Ui.edge(a), 0);
        sc.addView(row);
        into.addView(sc, Ui.matchWrap());
        return row;
    }

    private static LinearLayout card(Activity a, float w, View.OnClickListener l) {
        LinearLayout c = Ui.vertical(a);
        int p = Ui.dp(a, 6);
        c.setPadding(p, p, p, p);
        c.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, w) + 2 * p, ViewGroup.LayoutParams.WRAP_CONTENT));
        return Ui.tap(c, 12, l);
    }

    private static float cardWidth(Activity a) { return Ui.compact(a) ? 104 : 148; }

    static void shows(final Activity a, LinearLayout into, List<Show> shows, final Runnable changed) {
        LinearLayout row = strip(a, into);
        float w = cardWidth(a);
        for (final Show s : shows) {
            LinearLayout c = card(a, w, v -> Rows.open(a, s));
            ImageView art = Ui.art(a, w, 8);
            ImageLoader.load(a, s.imageUrl, s.name(), art, Ui.dp(a, w));
            c.addView(art);
            c.addView(Ui.lines(Ui.text(a, s.name(), 14, Ui.TEXT, Ui.MEDIUM), 2), Ui.margins(a, Ui.matchWrap(), 0, 8, 0, 0));
            String by = s.author.contains("@") ? "" : s.author;
            if (!by.isEmpty() && !Search.fold(by).equals(Search.fold(s.title)))
                c.addView(Ui.lines(Ui.text(a, by, 12, Ui.SUBTLE, Ui.REGULAR), 1), Ui.margins(a, Ui.matchWrap(), 0, 3, 0, 0));
            c.setOnLongClickListener(v -> { Menus.show(a, s, changed); return true; });
            c.setContentDescription(s.name() + (by.isEmpty() ? "" : ", " + by));
            row.addView(c);
        }
    }

    /** Returns the play badges, each tagged with its episode, so they can follow playback without a rebuild. */
    static List<ImageView> episodes(final Activity a, LinearLayout into, List<Episode> eps, final Runnable changed) {
        LinearLayout row = strip(a, into);
        List<ImageView> badges = new java.util.ArrayList<>();
        float w = cardWidth(a);
        Store store = new Store(a);
        for (final Episode e : eps) {
            LinearLayout c = card(a, w, v -> { Rows.playOrOpen(a, e); });
            FrameLayout f = new FrameLayout(a);
            ImageView art = Ui.art(a, w, 8);
            ImageLoader.load(a, e.art(), e.showTitle, art, Ui.dp(a, w));
            f.addView(art, new FrameLayout.LayoutParams(Ui.dp(a, w), Ui.dp(a, w)));
            ImageView play = Ui.icon(a, Rows.isPlaying(e) ? R.drawable.ic_pause_fill : R.drawable.ic_play_arrow_fill, 32, Ui.ON_ACCENT);
            int p = Ui.dp(a, 5);
            play.setPadding(p, p, p, p);
            play.setBackground(Ui.round(a, Ui.ACCENT, 16));
            FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(Ui.dp(a, 32), Ui.dp(a, 32), Gravity.BOTTOM | Gravity.END);
            pl.setMargins(0, 0, Ui.dp(a, 6), Ui.dp(a, 8));
            f.addView(play, pl);
            c.addView(f);
            float heard = store.played(e.audioUrl) ? 0 : Rows.heard(store, e);
            if (heard > 0.004f) {
                Ui.Bar bar = new Ui.Bar(a);
                bar.set(heard);
                c.addView(bar, Ui.margins(a, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 3)), 0, 7, 0, 0));
            }
            c.addView(Ui.lines(Ui.text(a, e.title, 14, Rows.isCurrent(e) ? Ui.ACCENT : Ui.TEXT, Ui.MEDIUM), 2), Ui.margins(a, Ui.matchWrap(), 0, 7, 0, 0));
            String m = Rows.meta(a, store, e, heard <= 0.004f);
            c.addView(Ui.lines(Ui.text(a, m, 12, Ui.SUBTLE, Ui.REGULAR), 1), Ui.margins(a, Ui.matchWrap(), 0, 3, 0, 0));
            c.setOnLongClickListener(v -> { Menus.episode(a, e, changed); return true; });
            c.setContentDescription("Play " + e.title + ", " + e.showTitle + ", " + m);
            row.addView(c);
            play.setTag(e);
            badges.add(play);
        }
        return badges;
    }

    interface Cell { View make(int i); }

    /** Equal-width grid. */
    static View grid(Activity a, LinearLayout into, int count, int cols, float gap, Cell cell) {
        LinearLayout g = Ui.vertical(a);
        g.setPadding(Ui.edge(a) - Ui.dp(a, gap / 2), 0, Ui.edge(a) - Ui.dp(a, gap / 2), 0);
        for (int i = 0; i < count; i += cols) {
            LinearLayout r = new LinearLayout(a);
            for (int j = 0; j < cols; j++) {
                LinearLayout.LayoutParams lp = Ui.margins(a, Ui.weight(1), gap / 2, gap / 2, gap / 2, gap / 2);
                r.addView(i + j < count ? cell.make(i + j) : new View(a), lp);
            }
            g.addView(r, Ui.matchWrap());
        }
        into.addView(g, Ui.matchWrap());
        return g;
    }

    /** Spotify-style shortcut: small artwork and a name in a filled box. */
    static View shortcut(final Activity a, final Show s, boolean fresh, final Runnable changed) {
        LinearLayout c = Ui.horizontal(a);
        c.setBackground(Ui.round(a, Ui.CARD_HI, 6));
        Ui.roundCorners(a, c, 6);
        int h = Ui.compact(a) ? 46 : 56;
        ImageView art = new ImageView(a);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ImageLoader.load(a, s.imageUrl, s.name(), art, Ui.dp(a, h));
        c.addView(art, new LinearLayout.LayoutParams(Ui.dp(a, h), Ui.dp(a, h)));
        TextView t = Ui.lines(Ui.text(a, s.name(), 13, Ui.TEXT, Ui.BOLD), 2);
        c.addView(t, Ui.margins(a, Ui.weight(1), 8, 0, 6, 0));
        if (fresh) {
            View dot = new View(a);
            dot.setBackground(Ui.round(a, Ui.ACCENT, 4));
            c.addView(dot, Ui.margins(a, new LinearLayout.LayoutParams(Ui.dp(a, 7), Ui.dp(a, 7)), 0, 0, 8, 0));
        }
        Ui.tap(c, 6, v -> Rows.open(a, s));
        c.setOnLongClickListener(v -> { Menus.show(a, s, changed); return true; });
        c.setContentDescription(s.name() + (fresh ? ", new episode" : ""));
        return c;
    }

    /** Coloured Browse tile with a tilted cover in the corner. */
    static View topic(final Activity a, String name, int color, String image, String imageName, int count, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(a);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{color, Ui.mix(color, 0xFF000000, 0.28f)});
        bg.setCornerRadius(Ui.dp(a, 8));
        f.setBackground(bg);
        Ui.roundCorners(a, f, 8);
        boolean small = Ui.compact(a);
        int h = Ui.dp(a, small ? 74 : 98);
        f.setMinimumHeight(h);
        ImageView art = Ui.art(a, small ? 46 : 66, 5);
        ImageLoader.load(a, image, imageName, art, Ui.dp(a, 66));
        int s = Ui.dp(a, small ? 46 : 66);
        FrameLayout.LayoutParams al = new FrameLayout.LayoutParams(s, s, Gravity.BOTTOM | Gravity.END);
        al.setMargins(0, 0, -s / 6, -s / 10);
        art.setRotation(22);
        f.addView(art, al);
        LinearLayout t = Ui.vertical(a);
        t.setPadding(Ui.dp(a, 11), Ui.dp(a, 11), Ui.dp(a, 11), Ui.dp(a, 8));
        TextView n = Ui.lines(Ui.text(a, name, 15, 0xFFFFFFFF, Ui.BOLD), 2);
        t.addView(n, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        t.addView(Ui.text(a, Ui.count(count, "show"), 12, 0xF2FFFFFF, Ui.REGULAR), Ui.margins(a, Ui.wrap(), 0, 4, 0, 0));
        f.addView(t);
        Ui.tap(f, 8, l);
        f.setForeground(Ui.focusOn(a, 8));
        f.setContentDescription(name + ", " + Ui.count(count, "show"));
        return f;
    }
}
