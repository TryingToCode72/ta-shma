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
        int air = Ui.dp(a, Ui.compact(a) ? 3 : 6);
        h.setPadding(Ui.edge(a), air, Ui.dp(a, 10), air);
        h.setMinimumHeight(Ui.touch(a, Ui.compact(a) ? 44 : 48));             // the same with and without the arrow
        LinearLayout t = Ui.vertical(a);
        if (sub != null) t.addView(Ui.lines(Ui.text(a, sub, 12, Ui.SUBTLE, Ui.REGULAR), 1), Ui.margins(a, Ui.matchWrap(), 0, 0, 0, 3));
        t.addView(Ui.section(a, title));
        h.addView(t, Ui.weight(1));
        if (seeAll != null) {
            h.addView(Ui.icon(a, R.drawable.ic_chevron_right, 24, Ui.SUBTLE));
            Ui.asButton(Ui.tap(h, 8, seeAll)).setContentDescription(title + ", see all");
            Ui.rowFocus(h);
        }
        return h;
    }

    static LinearLayout.LayoutParams gapAbove(Activity a) { return Ui.margins(a, Ui.matchWrap(), 0, Ui.compact(a) ? 6 : 22, 0, 0); }

    /** Left and right stop at the ends instead of jumping to another part of the screen. */
    private static final class Strip extends HorizontalScrollView {
        private boolean snap, flung;      // rows of cards come to rest with a card at the margin
        private int edge;

        Strip(Activity a) { super(a); }

        private boolean rtl() { return getLayoutDirection() == LAYOUT_DIRECTION_RTL; }

        // with a fading edge, chips dissolve before a button at the right instead of being cut off
        @Override protected float getLeftFadingEdgeStrength() { return getScrollX() == 0 ? 0 : super.getLeftFadingEdgeStrength(); }

        private int nearest(int x) {
            LinearLayout row = (LinearLayout) getChildAt(0);
            int best = 0;
            for (int i = 0; i < row.getChildCount(); i++) {
                int at = row.getChildAt(i).getLeft() - edge;
                if (Math.abs(at - x) < Math.abs(best - x)) best = at;
            }
            return best;
        }

        @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect r) {
            return snap && !rtl() ? Math.max(0, Math.min(r.left - edge, getChildAt(0).getWidth() - getWidth())) - getScrollX() : super.computeScrollDeltaToGetChildRectOnScreen(r);
        }

        @Override public void fling(int v) {
            flung = true;
            if (!snap || rtl()) super.fling(v);
            else smoothScrollTo(nearest(getScrollX() + v / 5), 0);
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            flung = false;
            boolean r = super.onTouchEvent(e);
            if (snap && !flung && !rtl() && (e.getActionMasked() == android.view.MotionEvent.ACTION_UP || e.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL)) smoothScrollTo(nearest(getScrollX()), 0);
            return r;
        }

        @Override public View focusSearch(View focused, int dir) { return within(this, focused, super.focusSearch(focused, dir), dir); }
    }

    private static final class GridRow extends LinearLayout {
        GridRow(Activity a) { super(a); }

        @Override public View focusSearch(View focused, int dir) { return within(this, focused, super.focusSearch(focused, dir), dir); }
    }

    private static View within(ViewGroup box, View from, View to, int dir) {
        if (dir != View.FOCUS_LEFT && dir != View.FOCUS_RIGHT) return to;
        for (android.view.ViewParent p = to == null ? null : to.getParent(); p != null; p = p.getParent()) if (p == box) return to;
        // a button in the same line as the strip, such as Sort
        if (to != null && box instanceof Strip && to.getParent() == box.getParent() && ((LinearLayout) box.getParent()).getOrientation() == LinearLayout.HORIZONTAL) return to;
        return from;
    }

    /** Chips with something else to their right: they fade out before it. */
    static LinearLayout stripBeside(Activity a, LinearLayout line) {
        LinearLayout row = strip(a, line);
        View s = (View) row.getParent();
        s.setLayoutParams(Ui.weight(1));
        s.setHorizontalFadingEdgeEnabled(true);
        s.setFadingEdgeLength(Ui.dp(a, 24));
        return row;
    }

    static LinearLayout strip(Activity a, LinearLayout into) {
        HorizontalScrollView sc = new Strip(a);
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

    private static LinearLayout cards(Activity a, LinearLayout into) {
        LinearLayout row = strip(a, into);
        Strip s = (Strip) row.getParent();
        s.snap = true;
        s.edge = Ui.edge(a) - Ui.dp(a, 6);
        return row;
    }

    private static LinearLayout card(Activity a, float w, View.OnClickListener l) {
        LinearLayout c = Ui.vertical(a);
        int p = Ui.dp(a, 6);
        c.setPadding(p, p, p, p);
        c.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, w) + 2 * p, ViewGroup.LayoutParams.WRAP_CONTENT));
        return Ui.asButton(Ui.tap(c, 12, l));
    }

    private static float cardWidth(Activity a) { return Ui.compact(a) ? 104 : 148; }

    static void shows(final Activity a, LinearLayout into, List<Show> shows, final Runnable changed) {
        LinearLayout row = cards(a, into);
        float w = cardWidth(a);
        for (final Show s : shows) {
            LinearLayout c = card(a, w, v -> Rows.open(a, s));
            ImageView art = Ui.art(a, w, 8);
            ImageLoader.load(a, s.imageUrl, s.name(), art, Ui.dp(a, w));
            c.addView(art);
            c.addView(Ui.lines(Ui.text(a, s.name(), 14, Ui.TEXT, Ui.MEDIUM), 2), Ui.margins(a, Ui.matchWrap(), 0, 8, 0, 0));
            String by = Rows.host(s);
            if (!by.isEmpty())
                c.addView(Ui.lines(Ui.text(a, by, 12, Ui.SUBTLE, Ui.REGULAR), 1), Ui.margins(a, Ui.matchWrap(), 0, 3, 0, 0));
            c.setOnLongClickListener(v -> { Menus.show(a, s, changed); return true; });
            c.setContentDescription(s.name() + (by.isEmpty() ? "" : ", " + by));
            row.addView(c);
        }
    }

    /** Can't be played just now. */
    private static boolean gone(Activity a, Episode e) { return Base.offline && Downloads.state(a, e.audioUrl) != Downloads.DONE; }

    /** Returns the play badges, each tagged with its episode, so they can follow playback without a rebuild. */
    static List<ImageView> episodes(final Activity a, LinearLayout into, List<Episode> eps, final Runnable changed) {
        LinearLayout row = cards(a, into);
        List<ImageView> badges = new java.util.ArrayList<>();
        float w = cardWidth(a);
        Store store = new Store(a);
        boolean progress = false;
        for (Episode e : eps) if (!store.played(e.audioUrl) && Rows.heard(store, e) > 0.004f) progress = true;
        for (final Episode e : eps) {
            LinearLayout c = card(a, w, v -> { Rows.playOrOpen(a, e); });
            FrameLayout f = new FrameLayout(a);
            ImageView art = Ui.art(a, w, 8);
            ImageLoader.load(a, e.art(), e.showTitle, art, Ui.dp(a, w));
            f.addView(art, new FrameLayout.LayoutParams(Ui.dp(a, w), Ui.dp(a, w)));
            ImageView play = badge(a, e, 32);
            FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44), Gravity.BOTTOM | Gravity.END);
            pl.setMargins(0, 0, 0, Ui.dp(a, 2));
            f.addView(play, pl);
            c.addView(f);
            float heard = store.played(e.audioUrl) ? 0 : Rows.heard(store, e);
            Ui.Bar bar = new Ui.Bar(a);
            bar.fill = Ui.HEARD;
            bar.set(heard);
            bar.setVisibility(heard > 0.004f ? View.VISIBLE : View.INVISIBLE);       // always takes its place, so titles line up
            if (progress) c.addView(bar, Ui.margins(a, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 3)), 0, 7, 0, 0));
            c.addView(Ui.lines(Ui.text(a, e.showTitle, 12, Ui.SUBTLE, Ui.REGULAR), 1), Ui.margins(a, Ui.matchWrap(), 0, 7, 0, 0));
            c.addView(Ui.lines(Ui.text(a, e.title, 14, Rows.isCurrent(e) ? Ui.ACCENT : Ui.TEXT, Ui.MEDIUM), 2), Ui.margins(a, Ui.matchWrap(), 0, 2, 0, 0));
            String m = Rows.meta(a, store, e, false);
            if (gone(a, e)) { f.setAlpha(0.45f); m = "Not downloaded"; }
            c.addView(Ui.lines(Ui.text(a, m, 12, Ui.SUBTLE, Ui.REGULAR), 1), Ui.margins(a, Ui.matchWrap(), 0, 3, 0, 0));
            c.setTag("ep:" + e.audioUrl);
            c.setTag(R.id.episode, e);
            c.setOnLongClickListener(v -> { Menus.episode(a, e, changed); return true; });
            row.addView(c);
            play.setTag(e);
            speak(play);
            badges.add(play);
        }
        return badges;
    }

    /** Play or pause on a card's badge, and the same in words for TalkBack. */
    static void speak(ImageView badge) {
        Episode e = (Episode) badge.getTag();
        Activity a = (Activity) badge.getContext();
        badge.setImageResource(Rows.isPlaying(e) ? R.drawable.ic_pause_fill : R.drawable.ic_play_arrow_fill);
        // the pause sign pauses; the rest of the card opens the player. A card that isn't playing is one big play button
        if (Rows.isCurrent(e)) badge.setOnClickListener(v -> Rows.toggle(a)); else { badge.setOnClickListener(null); badge.setClickable(false); }
        badge.setFocusable(false);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        View card = badge;
        while (card != null && !(card.getTag() instanceof String)) card = card.getParent() instanceof View ? (View) card.getParent() : null;
        if (card == null) return;
        String rest = e.title + ", " + e.showTitle;
        card.setContentDescription(Rows.isCurrent(e) ? (Rows.isPlaying(e) ? "Playing, " : "Paused, ") + rest + ", opens the player"
                : "Play " + rest + ", " + (gone(a, e) ? "Not downloaded, " : "") + Rows.meta(a, new Store(a), e, true));
    }

    private static ImageView badge(Activity a, Episode e, float size) {
        ImageView play = Ui.icon(a, Rows.isPlaying(e) ? R.drawable.ic_pause_fill : R.drawable.ic_play_arrow_fill, size, Ui.BG);
        int air = Ui.dp(a, 6), p = air + Ui.dp(a, 5);                  // what can be touched is bigger than what is drawn
        play.setBackground(new android.graphics.drawable.InsetDrawable(Ui.round(a, Ui.TEXT, size / 2), air));
        play.setPadding(p, p, p, p);
        play.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, size) + 2 * air, Ui.dp(a, size) + 2 * air));
        return play;
    }

    /**
     * Wide cards with room for a whole title: small artwork, two lines and a play badge.
     * Several to a column on normal phones, one on the small screen.
     */
    static List<ImageView> wide(final Activity a, LinearLayout into, List<Episode> eps, final Runnable changed) {
        LinearLayout row = cards(a, into);
        List<ImageView> badges = new java.util.ArrayList<>();
        boolean small = Ui.compact(a);
        int per = small ? 1 : 3;
        Store store = new Store(a);
        LinearLayout col = null;
        int screen = a.getResources().getDisplayMetrics().widthPixels;
        for (int i = 0; i < eps.size(); i++) {
            final Episode e = eps.get(i);
            if (i % per == 0) {
                col = Ui.vertical(a);
                row.addView(col, new LinearLayout.LayoutParams(Math.min(Ui.dp(a, 380), screen * (eps.size() <= per ? 94 : Ui.tiny(a) ? 91 : 84) / 100), ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            LinearLayout c = Ui.horizontal(a);
            c.setPadding(Ui.dp(a, 6), Ui.dp(a, 6), 0, Ui.dp(a, 6));
            ImageView art = Ui.art(a, 60, 6);
            ImageLoader.load(a, e.art(), e.showTitle, art, Ui.dp(a, 60));
            c.addView(art);
            LinearLayout t = Ui.vertical(a);
            if (!e.showTitle.isEmpty() && !(small && a.getResources().getConfiguration().fontScale >= 1.5f)) t.addView(Ui.lines(Ui.text(a, e.showTitle, 12, Ui.SUBTLE, Ui.REGULAR), 1), Ui.margins(a, Ui.matchWrap(), 0, 0, 0, 2));
            t.addView(Ui.lines(Ui.text(a, e.title, 14, Rows.isCurrent(e) ? Ui.ACCENT : Ui.TEXT, Ui.MEDIUM), 2));
            float heard = store.played(e.audioUrl) ? 0 : Rows.heard(store, e);
            String m = Rows.meta(a, store, e, heard <= 0.004f);
            if (gone(a, e)) { art.setAlpha(0.45f); m = "Not downloaded \u00b7 " + m; }
            t.addView(Ui.lines(Ui.text(a, m, 12, Ui.SUBTLE, Ui.REGULAR), 1), Ui.margins(a, Ui.matchWrap(), 0, small ? 2 : 4, 0, 0));
            if (heard > 0.004f) {
                Ui.Bar bar = new Ui.Bar(a);
            bar.fill = Ui.HEARD;
                bar.set(heard);
                t.addView(bar, Ui.margins(a, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 3)), 0, 6, 0, 0));
            }
            c.addView(t, Ui.margins(a, Ui.weight(1), 12, 0, 4, 0));
            ImageView play = badge(a, e, 32);
            play.setTag(e);
            if (gone(a, e)) play.setAlpha(0.45f);
            badges.add(play);
            c.addView(play);
            Ui.asButton(Ui.tap(c, 8, v -> Rows.playOrOpen(a, e)));
            c.setTag("ep:" + e.audioUrl);
            c.setTag(R.id.episode, e);
            c.setOnLongClickListener(v -> { Menus.episode(a, e, changed); return true; });
            speak(play);
            col.addView(c, Ui.matchWrap());
        }
        return badges;
    }

    interface Cell { View make(int i); }

    /** Equal-width grid. */
    static View grid(Activity a, LinearLayout into, int count, int cols, float gap, Cell cell) {
        LinearLayout g = Ui.vertical(a);
        g.setPadding(Ui.edge(a) - Ui.dp(a, gap / 2), 0, Ui.edge(a) - Ui.dp(a, gap / 2), 0);
        for (int i = 0; i < count; i += cols) {
            LinearLayout r = new GridRow(a);
            for (int j = 0; j < cols; j++) {
                LinearLayout.LayoutParams lp = Ui.margins(a, new LinearLayout.LayoutParams(0, -1, 1), gap / 2, gap / 2, gap / 2, gap / 2);       // as high as the highest in its line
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
        c.setBackground(Ui.round(a, 0x1FFFFFFF, 8));
        Ui.roundCorners(a, c, 8);
        int h = Ui.compact(a) ? Ui.touch(a, 44) : Ui.dp(a, 56);
        ImageView art = new ImageView(a);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ImageLoader.load(a, s.imageUrl, s.name(), art, h);
        c.addView(art, new LinearLayout.LayoutParams(h, h));
        TextView t = Ui.cap(Ui.lines(Ui.text(a, s.name(), 13, Ui.TEXT, Ui.BOLD), 2), 1.3f);
        c.addView(t, Ui.margins(a, Ui.weight(1), 8, 0, 6, 0));
        if (fresh) {
            View dot = new View(a);
            dot.setBackground(Ui.round(a, Ui.ACCENT, 4));
            c.addView(dot, Ui.margins(a, new LinearLayout.LayoutParams(Ui.dp(a, 7), Ui.dp(a, 7)), 0, 0, 8, 0));
        }
        Ui.asButton(Ui.tap(c, 6, v -> Rows.open(a, s)));
        c.setOnLongClickListener(v -> { Menus.show(a, s, changed); return true; });
        c.setContentDescription(s.name() + (fresh ? ", new episode" : ""));
        return c;
    }

    /** Coloured tiles side by side, each with a small line over a name: {small line, name, colour, listener}. */
    static View tiles(final Activity a, LinearLayout into, List<Object[]> l) {
        final boolean small = Ui.compact(a);
        LinearLayout g = Ui.vertical(a);
        g.setPadding(Ui.edge(a) - Ui.dp(a, 4), Ui.dp(a, small ? 6 : 10), Ui.edge(a) - Ui.dp(a, 4), 0);
        int cols = small || a.getResources().getConfiguration().fontScale > 1.3f ? 2 : 3;
        for (int i = 0; i < l.size(); i += cols) {
            LinearLayout r = new GridRow(a);
            for (int j = i; j < Math.min(l.size(), i + cols); j++) {                   // one left over takes the whole line
                Object[] o = l.get(j);
                int color = (Integer) o[2];
                LinearLayout c = Ui.vertical(a);
                c.setGravity(Gravity.CENTER_VERTICAL);
                c.setMinimumHeight(small ? Ui.touch(a, 48) : Ui.dp(a, 58));
                c.setPadding(Ui.dp(a, 11), Ui.dp(a, 6), Ui.dp(a, 8), Ui.dp(a, 6));
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{color, Ui.mix(color, 0xFF000000, 0.28f)});
                bg.setCornerRadius(Ui.dp(a, 8));
                c.setBackground(bg);
                c.addView(Ui.lines(Ui.text(a, (String) o[0], 12, 0xF2FFFFFF, Ui.REGULAR), 1));
                c.addView(Ui.lines(Ui.text(a, (String) o[1], small ? 14 : 15, 0xFFFFFFFF, Ui.BOLD), 1), Ui.margins(a, Ui.matchWrap(), 0, 2, 0, 0));
                Ui.asButton(Ui.tap(c, 8, (View.OnClickListener) o[3]));
                c.setForeground(Ui.focusOver(a, 8));
                c.setContentDescription(o[0] + ": " + o[1] + ", find episodes");
                r.addView(c, Ui.margins(a, new LinearLayout.LayoutParams(0, -1, 1), 4, 0, 4, 8));
            }
            g.addView(r, Ui.matchWrap());
        }
        into.addView(g, Ui.matchWrap());
        return g;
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
        if (small && name.length() > 14 && a.getResources().getConfiguration().fontScale < 1.1f) name = name.replace(" & ", " &\u00a0");
        ImageView art = Ui.art(a, small ? 40 : 66, 5);
        ImageLoader.load(a, image, imageName, art, Ui.dp(a, 66));
        int s = Ui.dp(a, small ? 40 : 66);
        FrameLayout.LayoutParams al = new FrameLayout.LayoutParams(s, s, Gravity.BOTTOM | Gravity.END);
        al.setMargins(0, 0, -s / 6, -s / 10);
        art.setRotation(22);
        art.setElevation(Ui.dp(a, 5));
        f.addView(art, al);
        LinearLayout t = Ui.vertical(a);
        t.setPadding(Ui.dp(a, 11), Ui.dp(a, 11), Ui.dp(a, small ? 6 : 11), Ui.dp(a, 8));
        TextView n = Ui.lines(Ui.text(a, name, small ? 14 : 15, 0xFFFFFFFF, Ui.BOLD), 2);
        t.addView(n, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        t.addView(Ui.text(a, Ui.count(count, "show"), 12, 0xF2FFFFFF, Ui.REGULAR), Ui.margins(a, Ui.wrap(), 0, 4, 0, 0));
        f.addView(t);
        Ui.asButton(Ui.tap(f, 8, l));
        f.setForeground(Ui.focusOver(a, 8));
        f.setContentDescription(name + ", " + Ui.count(count, "show"));
        return f;
    }
}
