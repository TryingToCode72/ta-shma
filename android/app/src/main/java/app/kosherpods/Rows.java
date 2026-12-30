package app.kosherpods;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** List rows for shows and episodes, shared by every screen. */
final class Rows {
    /** Adapter over a list, with steady ids so keypad focus survives a refresh. */
    abstract static class Adapter<T> extends BaseAdapter {
        List<T> items = new ArrayList<>();

        abstract View row(View convert, T item, int pos);

        abstract String id(T item);

        void set(List<T> l) { items = new ArrayList<>(l); notifyDataSetChanged(); }

        @Override public int getCount() { return items.size(); }
        @Override public T getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i < items.size() ? id(items.get(i)).hashCode() : 0; }
        @Override public boolean hasStableIds() { return true; }
        /** Headings can't be chosen, so the keypad starts on the first real row. */
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { return i < items.size() && !(items.get(i) instanceof String); }
        @Override public View getView(int i, View convert, ViewGroup parent) { return row(convert, items.get(i), i); }

        /** Redraws what's on screen in place: cheaper than notifyDataSetChanged and keeps focus. */
        void rebind(ListView l) {
            int first = l.getFirstVisiblePosition() - l.getHeaderViewsCount();
            for (int i = 0; i < l.getChildCount(); i++) {
                int pos = first + i;
                View v = l.getChildAt(i);
                if (pos >= 0 && pos < items.size() && v.getTag() instanceof Holder) row(v, items.get(pos), pos);
            }
        }
    }

    static ListView list(Activity a) {
        ListView l = new Steady(a);
        l.setDivider(null);
        l.setSelector(new android.graphics.drawable.ColorDrawable(0));
        l.setItemsCanFocus(true);
        l.setClipToPadding(false);
        l.setVerticalScrollBarEnabled(false);
        l.setPadding(0, 0, 0, Ui.dp(a, 16));
        l.setOverScrollMode(View.OVER_SCROLL_NEVER);
        return l;
    }

    /** A ListView takes the focus from what is in its header every time its rows change. This one gives it back. */
    static class Steady extends ListView {
        Steady(Context c) {
            super(c);
            setVerticalFadingEdgeEnabled(true);              // rows dissolve under the page's title
            setFadingEdgeLength(Ui.dp(c, Ui.compact(c) ? 10 : 16));
        }

        @Override protected float getBottomFadingEdgeStrength() { return 0; }

        @Override protected void layoutChildren() {
            View f = isInTouchMode() ? null : findFocus(), top = f;
            while (top != null && top != this && top.getParent() != this) top = (View) top.getParent();
            boolean head = top != null && top != this && getPositionForView(top) < getHeaderViewsCount();
            super.layoutChildren();
            if (head && !f.isFocused() && f.isShown() && f.isAttachedToWindow()) f.requestFocus();
        }
    }

    /** Drag a row to the right to do something with it: the sign for it comes in from the left. */
    static void swipe(final View row, final int icon, final Runnable act) {
        final Context c = row.getContext();
        final int far = Ui.dp(c, 84), size = Ui.dp(c, 24), slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
        row.scrollTo(0, 0);
        row.getOverlay().clear();
        row.setOnTouchListener(new View.OnTouchListener() {
            private float x = Float.MAX_VALUE, y;
            private boolean on, past;
            private android.graphics.drawable.Drawable sign;

            @Override public boolean onTouch(View v, android.view.MotionEvent e) {
                float dx = e.getRawX() - x, dy = Math.abs(e.getRawY() - y);
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN: x = e.getRawX(); y = e.getRawY(); on = past = false; return false;
                    case android.view.MotionEvent.ACTION_MOVE:
                        if (!on && dx > slop * 1.5f && dx > 2 * dy) {
                            on = true;
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                            v.cancelLongPress();
                            v.setPressed(false);
                            sign = c.getDrawable(icon).mutate();
                            int t = (v.getHeight() - size) / 2;
                            sign.setBounds(-size - Ui.dp(c, 20), t, -Ui.dp(c, 20), t + size);
                            sign.setTint(Ui.SUBTLE);
                            v.getOverlay().add(sign);
                        }
                        if (!on) return false;
                        v.scrollTo(-(int) Math.max(0, dx < far ? dx : far + (dx - far) / 3), 0);
                        if (past != dx > far) {
                            past = !past;
                            sign.setTint(past ? Ui.ACCENT : Ui.SUBTLE);
                            if (past) v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        }
                        return true;
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL: {
                        if (!on) return false;
                        on = false;
                        final boolean yes = past && e.getActionMasked() == android.view.MotionEvent.ACTION_UP;
                        final android.graphics.drawable.Drawable d = sign;
                        android.animation.ObjectAnimator back = android.animation.ObjectAnimator.ofInt(v, "scrollX", 0);
                        back.setDuration(160);
                        back.addListener(new android.animation.AnimatorListenerAdapter() {
                            @Override public void onAnimationEnd(android.animation.Animator an) { v.getOverlay().remove(d); if (yes) act.run(); }
                        });
                        back.start();
                        return true;
                    }
                    default: return on;
                }
            }
        });
    }

    static final class Holder {
        ImageView art, icon1, icon2, more, play;
        TextView title, sub, about, meta;
        Ui.Bar bar;
        LinearLayout actions;
    }

    /** Right opens the menu of the highlighted row. */
    private static void keys(final Activity a, View row) {
        row.setOnKeyListener((v, code, e) -> {
            if (code != android.view.KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) v.performLongClick();
            return true;
        });
        row.setOnFocusChangeListener((v, on) -> { if (on && !v.isInTouchMode() && Ui.keypad(a)) v.postDelayed(() -> { if (v.isFocused() && v.hasWindowFocus()) Ui.tip(a, "row", "Press \u25b8 for more options", 2); }, 1500); });
    }

    // ---- shows ----

    /** Who presents it, unless that only repeats the title. */
    static String host(Show s) { return s.author.contains("@") || s.foldedAuthor().equals(s.foldedTitle()) ? "" : s.author.replace(" -- ", " \u2013 ").replaceFirst("^([\\p{L}'-]+), (Rabbi [^,]+)$", "$2 $1"); }

    private static void describe(View row, Store store, Show s, String extra) {
        String by = host(s);
        row.setContentDescription(s.name() + (by.isEmpty() ? "" : ", " + by) + (extra == null || extra.equals(by) ? "" : ", " + extra) + (store.isMine(s) ? ", following" : ""));
    }

    /** Artwork, title, host and a follow button (tick when followed). */
    static View show(final Activity a, View convert, final Show s, String extra, View.OnClickListener open, final Runnable changed) {
        final Store store = new Store(a);
        final Holder h;
        final LinearLayout row;
        if (convert != null && convert.getTag() instanceof Holder && ((Holder) convert.getTag()).meta == null) {
            row = (LinearLayout) convert;
            h = (Holder) row.getTag();
        } else {
            h = new Holder();
            row = Ui.horizontal(a);
            row.setPadding(Ui.edge(a), Ui.dp(a, 7), Ui.dp(a, 6), Ui.dp(a, 7));
            h.art = Ui.art(a, 56, 6);
            row.addView(h.art);
            LinearLayout t = Ui.vertical(a);
            h.title = Ui.lines(Ui.text(a, "", 16, Ui.TEXT, Ui.MEDIUM), 2);
            h.sub = Ui.lines(Ui.text(a, "", 13, Ui.SUBTLE, Ui.REGULAR), 1);
            t.addView(h.title);
            t.addView(h.sub, Ui.margins(a, Ui.matchWrap(), 0, 4, 0, 0));
            row.addView(t, Ui.margins(a, Ui.weight(1), 12, 0, 4, 0));
            h.more = Ui.iconButton(a, R.drawable.ic_add_circle, "", 44, 24, Ui.SUBTLE, null);
            h.more.setFocusable(false);     // keypad: right, or hold OK, on the row instead
            row.addView(Ui.upright(h.more, 24), new LinearLayout.LayoutParams(Ui.touch(a, 48), ViewGroup.LayoutParams.MATCH_PARENT));
            row.setTag(h);
        }
        h.title.setText(Ui.tied(s.name()));
        String by = host(s);
        String sub = extra != null ? extra : by;
        h.sub.setText(sub);
        h.sub.setVisibility(sub.isEmpty() ? View.GONE : View.VISIBLE);
        ImageLoader.load(a, s.imageUrl, s.name(), h.art, Ui.dp(a, 56));
        followIcon(h.more, store.isMine(s), s);
        h.more.setOnClickListener(v -> {
            toggleFollow(a, s, () -> { followIcon(h.more, store.isMine(s), s); describe(row, store, s, extra); if (changed != null) changed.run(); });
        });
        Ui.asButton(Ui.tap(row, 10, open));
        row.setOnLongClickListener(v -> { Menus.show(a, s, changed); return true; });
        Ui.rowFocus(row);
        keys(a, row);
        describe(row, store, s, extra);
        return row;
    }

    static void followIcon(ImageView v, boolean on, Show s) {
        Ui.setIcon(v, on ? R.drawable.ic_check_circle_fill : R.drawable.ic_add_circle, on ? Ui.TEXT : Ui.SUBTLE,
                (on ? "Unfollow " : "Follow ") + s.name());
    }

    static void toggleFollow(final Activity a, final Show s, final Runnable changed) {
        final Store store = new Store(a);
        final boolean on = !store.isMine(s);
        store.setMine(s.feedUrl, on);
        if (on) { Library l = new Library(a); l.setLastFeedCheck(0); l.setNewestSeen(s.feedUrl, 0); }     // fetch its episodes for Home
        changed.run();
        Ui.snack(a, on ? "Following " + s.name() : "Unfollowed " + s.name(), "Undo", () -> { store.setMine(s.feedUrl, !on); changed.run(); });
    }

    static void open(Activity a, Show s) {
        a.startActivity(new android.content.Intent(a, EpisodesActivity.class).putExtra("feed", s.feedUrl));
    }

    // ---- episodes ----

    static boolean isCurrent(Episode e) {
        PlayerService s = PlayerService.get();
        return s != null && s.episode() != null && s.episode().audioUrl.equals(e.audioUrl);
    }

    static boolean isPlaying(Episode e) { return isCurrent(e) && PlayerService.get().isPlaying(); }

    /** Fraction heard, 0 when not started. */
    static float heard(Store store, Episode e) {
        PlayerService s = PlayerService.get();
        long d = isCurrent(e) && s.duration() > 0 ? s.duration() : e.durationMs();
        long p = isCurrent(e) && s.duration() > 0 ? s.position() : store.position(e.audioUrl);
        return d > 0 ? Math.min(1f, p / (float) d) : 0;
    }

    /** "Today · 23 min left" */
    static String meta(Activity a, Store store, Episode e, boolean withDate) {
        String m = meta(store, e, withDate ? when(a, e) : "");
        return m.isEmpty() ? Ui.day(a, e.pubMillis) : m;                // no length in the feed
    }

    private static String meta(Store store, Episode e, String day) {
        float f = heard(store, e);
        long d = e.durationMs();
        if (e.next && f == 0) day = "Next";
        String len = store.played(e.audioUrl) ? "Played" : f > 0 && d > 0 ? Ui.length((long) (d * (1 - f))) + " left" : Ui.length(d);
        return day.isEmpty() ? len : len.isEmpty() ? day : day + " \u00b7 " + len;
    }

    /** Date, and season and episode number when the feed has them. */
    private static String when(Activity a, Episode e) {
        String n = e.number > 0 ? (e.season > 0 ? "S" + e.season + " E" : "Episode ") + e.number : "", d = Ui.day(a, e.pubMillis);
        return n.isEmpty() ? d : d.isEmpty() ? n : d + " \u00b7 " + n;
    }

    /** Play or pause what is loaded; where that needs mobile data that is off, ask first. */
    static void toggle(Activity a) {
        PlayerService s = PlayerService.get();
        if (s == null || s.episode() == null) return;
        if (!s.isPlaying() && !s.isPreparing() && s.blocked()) play(a, s.episode()); else s.toggle();
    }

    static void playOrOpen(Activity a, Episode e) {
        if (isCurrent(e)) { PlayerActivity.open(a); return; }
        play(a, e);
    }

    static void play(Activity a, Episode e) {
        Show s = new Store(a).find(e.feedUrl);
        if (s == null) { Ui.toast(a, "That show is no longer allowed."); return; }
        if (!Downloads.online(a) && Downloads.local(a, e.audioUrl) == null) {
            new Sheet(a).title("You're offline").message("This episode isn't downloaded.")
                    .row(R.drawable.ic_download_done_fill, "See what's downloaded", () -> EpisodeListActivity.open(a, EpisodeListActivity.DOWNLOADS))
                    .row(R.drawable.ic_schedule, "Play it when the connection is back", () -> { PlayerService.patient = e.audioUrl; PlayerService.play(a, s, e); }).show();
            return;
        }
        if (Downloads.online(a) && !Downloads.canStream(a) && !e.audioUrl.equals(PlayerService.anyway) && Downloads.local(a, e.audioUrl) == null) {
            new Sheet(a).title("You're on mobile data").message("Playing over mobile data is switched off in Settings.")
                    .row(R.drawable.ic_play_arrow_fill, "Play this one anyway", () -> { PlayerService.anyway = e.audioUrl; PlayerService.play(a, s, e); })
                    .row(R.drawable.ic_download_done_fill, "See what's downloaded", () -> EpisodeListActivity.open(a, EpisodeListActivity.DOWNLOADS)).show();
            return;
        }
        PlayerService.play(a, s, e);
    }

    /**
     * An episode. withShow adds artwork and the show's name (Library, search); without it the row
     * carries a summary and its own buttons (show page).
     */
    static View episode(final Activity a, View convert, final Episode e, final boolean withShow, String metaOverride, final Runnable changed) {
        final Store store = new Store(a);
        final Library lib = new Library(a);
        final boolean small = Ui.compact(a);
        final Holder h;
        final LinearLayout row;
        if (convert != null && convert.getTag() instanceof Holder && ((Holder) convert.getTag()).meta != null) {
            row = (LinearLayout) convert;
            h = (Holder) row.getTag();
        } else {
            h = new Holder();
            row = Ui.vertical(a);
            int air = Ui.tiny(a) ? 10 : 8;
            row.setPadding(Ui.edge(a), Ui.dp(a, withShow ? air : 12), Ui.dp(a, 6), Ui.dp(a, withShow ? air : small ? 10 : 0));
            LinearLayout top = Ui.horizontal(a);
            if (withShow) { h.art = Ui.art(a, 56, 6); top.addView(h.art); }
            LinearLayout t = Ui.vertical(a);
            h.sub = Ui.lines(Ui.text(a, "", 12, Ui.SUBTLE, Ui.REGULAR), 1);
            h.title = Ui.lines(Ui.text(a, "", withShow ? 15 : 16, Ui.TEXT, Ui.MEDIUM), 2);
            h.about = Ui.lines(Ui.text(a, "", 13, Ui.SUBTLE, Ui.REGULAR), small ? 1 : 2);
            if (small && a.getResources().getConfiguration().fontScale >= 1.5f) h.title.setMaxLines(3);
            h.meta = Ui.lines(Ui.text(a, "", 13, Ui.SUBTLE, Ui.REGULAR), 1);
            h.bar = new Ui.Bar(a);
            h.bar.fill = Ui.HEARD;
            boolean strip = !withShow && !small;             // room for a line of buttons under the text
            if (withShow || strip) t.addView(h.sub, Ui.margins(a, Ui.matchWrap(), 0, 0, 0, 3));
            t.addView(h.title, Ui.margins(a, Ui.matchWrap(), 0, 0, strip ? 10 : 0, 0));
            if (!withShow) t.addView(h.about, Ui.margins(a, Ui.matchWrap(), 0, 5, 10, 0));
            LinearLayout m = Ui.horizontal(a);
            h.icon1 = Ui.icon(a, R.drawable.ic_arrow_circle_down_fill, Ui.tiny(a) ? 19 : 15, Ui.GREEN);
            h.icon2 = Ui.icon(a, R.drawable.ic_playlist_play, 15, Ui.TEXT);
            m.addView(h.icon1, Ui.margins(a, (LinearLayout.LayoutParams) h.icon1.getLayoutParams(), 0, 0, 4, 0));
            m.addView(h.icon2, Ui.margins(a, (LinearLayout.LayoutParams) h.icon2.getLayoutParams(), 0, 0, 4, 0));
            m.addView(h.meta, Ui.weight(1));
            if (!strip) t.addView(m, Ui.margins(a, Ui.matchWrap(), 0, withShow ? 3 : 6, 0, 0));
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 3));
            bl.topMargin = Ui.dp(a, 6);
            bl.rightMargin = Ui.dp(a, 10);
            t.addView(h.bar, bl);
            top.addView(t, Ui.margins(a, Ui.weight(1), withShow ? 12 : 0, 0, Ui.tiny(a) ? -9 : 0, 0));            // the free part of the button beside it
            row.addView(top, Ui.matchWrap());
            if (withShow || small) {
                h.more = Ui.iconButton(a, R.drawable.ic_more_vert, "More options", 42, 22, Ui.SUBTLE, null);
                h.more.setFocusable(false);
                h.more.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);      // the row offers the same
                top.addView(small ? Ui.upright(h.more, 22) : h.more, new LinearLayout.LayoutParams(Ui.touch(a, 48), small ? ViewGroup.LayoutParams.MATCH_PARENT : Ui.dp(a, 48)));       // tall, so it is easy to hit
            } else {
                h.actions = Ui.horizontal(a);
                h.actions.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                h.actions.setPadding(0, 0, Ui.dp(a, 10), 0);
                row.addView(h.actions, Ui.margins(a, Ui.matchWrap(), -12, 0, 0, 0));
                View line = new View(a);
                line.setBackgroundColor(0x14FFFFFF);
                row.addView(line, Ui.margins(a, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1), 0, 4, 10, 0));
            }
            row.setTag(h);
        }
        boolean done = store.played(e.audioUrl), now = isCurrent(e);
        h.title.setText(Ui.mixed(e.title));
        h.title.setTextColor(now ? Ui.ACCENT : done ? Ui.SUBTLE : Ui.TEXT);
        if (withShow) {
            ImageLoader.load(a, e.art(), e.showTitle, h.art, Ui.dp(a, 56));
            h.sub.setText(e.showTitle);
        } else {
            h.about.setText(e.blurb());
            h.about.setVisibility(e.blurb().isEmpty() || small ? View.GONE : View.VISIBLE);
        }
        if (h.actions != null) h.sub.setText(when(a, e));
        String m = metaOverride != null ? metaOverride : now && small ? meta(store, e, "") : withShow && small ? meta(store, e, Ui.day(a, e.pubMillis)) : Ui.tiny(a) ? meta(store, e, Ui.day(a, e.pubMillis)) : meta(a, store, e, h.actions == null);        // on the small screen the time must fit
        if (m.isEmpty()) m = Ui.day(a, e.pubMillis);
        int dl = Downloads.state(a, e.audioUrl);
        if (dl == Downloads.RUNNING || dl == Downloads.QUEUED || dl == Downloads.FAILED) m = Downloads.label(a, e.audioUrl) + (m.isEmpty() ? "" : " \u00b7 " + m);
        else if (Base.offline && dl != Downloads.DONE && small && metaOverride == null && !now) { m = meta(store, e, Ui.day(a, e.pubMillis)); m = "Not downloaded" + (m.isEmpty() ? "" : " \u00b7 " + m); }
        else if (Base.offline && dl != Downloads.DONE) m = "Not downloaded" + (m.isEmpty() ? "" : " \u00b7 " + m);
        if (now) m = (isPlaying(e) ? "Playing" : "Paused") + (m.isEmpty() ? "" : " \u00b7 " + m);
        h.meta.setText(m);
        h.meta.setTextColor(now ? Ui.ACCENT : dl == Downloads.FAILED ? Ui.RED : Ui.SUBTLE);
        h.icon1.setVisibility(dl == Downloads.DONE ? View.VISIBLE : View.GONE);
        boolean queued = lib.inQueue(e.audioUrl);
        h.icon2.setVisibility(queued && h.actions == null && !(Ui.tiny(a) && withShow && dl == Downloads.DONE) ? View.VISIBLE : View.GONE);
        float f = done ? 0 : heard(store, e);
        h.bar.setVisibility(f > 0.004f ? View.VISIBLE : View.GONE);
        h.bar.set(f);
        boolean off = Base.offline && dl != Downloads.DONE;                         // can't be played now: quieter, but still easy to read
        for (View v : new View[]{h.art, h.icon1, h.icon2, h.more, h.actions, h.bar}) if (v != null) v.setAlpha(off ? 0.45f : 1f);
        for (View v : new View[]{h.title, h.sub, h.about, h.meta}) if (v.getParent() != h.actions || h.actions == null) v.setAlpha(off ? 0.72f : 1f);
        row.setTag(R.id.episode, e);
        swipe(row, queued ? R.drawable.ic_remove : R.drawable.ic_playlist_add, () -> { Menus.toggleQueue(a, e); changed.run(); });
        if (h.more != null) h.more.setOnClickListener(v -> Menus.episode(a, e, changed));
        if (h.actions != null) actions(a, h, e, dl, queued, changed);
        // where the row has its own play button, the rest of it opens the episode, as in Spotify
        Ui.tap(row, 10, v -> { if (h.actions != null && !Ui.keypad(a)) EpisodeActivity.open(a, e); else playOrOpen(a, e); });
        Ui.rowFocus(row);
        keys(a, row);
        row.setOnLongClickListener(v -> { Menus.episode(a, e, changed); return true; });
        spoken(a, row, e, queued, dl, changed);
        row.setContentDescription(e.title + ". " + (withShow ? e.showTitle + ". " : "") + (h.actions != null ? when(a, e) + ". " : "") + m + (dl == Downloads.DONE ? ". Downloaded" : "") + (queued ? ". In Up Next" : ""));
        return row;
    }

    /** What TalkBack offers for an episode without opening its menu. */
    private static void spoken(final Activity a, View row, final Episode e, final boolean queued, final int dl, final Runnable changed) {
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo i) {
                super.onInitializeAccessibilityNodeInfo(v, i);
                i.setClassName("android.widget.Button");
                i.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.a11y_queue, queued ? "Remove from Up Next" : "Add to Up Next"));
                if (!isCurrent(e)) i.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.a11y_play, "Play"));
                i.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.a11y_save, new Library(a).isSaved(e.audioUrl) ? "Remove from Saved" : "Save episode"));
                i.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.a11y_more, "More options"));
                i.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.a11y_download, dl == Downloads.NONE || dl == Downloads.FAILED ? "Download" : dl == Downloads.DONE ? "Delete download" : "Cancel download"));
            }
            @Override public boolean performAccessibilityAction(View v, int action, android.os.Bundle b) {
                if (action == R.id.a11y_queue) { Menus.toggleQueue(a, e); changed.run(); return true; }
                if (action == R.id.a11y_play) { play(a, e); return true; }
                if (action == R.id.a11y_save) { Menus.toggleSaved(a, e); changed.run(); return true; }
                if (action == R.id.a11y_more) { Menus.episode(a, e, changed); return true; }
                if (action == R.id.a11y_download) { Menus.toggleDownload(a, e); changed.run(); return true; }
                return super.performAccessibilityAction(v, action, b);
            }
        });
    }

    /** Queue, download, more ... play: the button strip under an episode on normal phones. */
    private static void actions(final Activity a, Holder h, final Episode e, int dl, boolean queued, final Runnable changed) {
        if (h.actions.getChildCount() == 0) {
            for (int i = 0; i < 3; i++) {
                ImageView b = Ui.iconButton(a, R.drawable.ic_more_vert, "", 46, 23, Ui.SUBTLE, null);
                b.setFocusable(false);
                h.actions.addView(b);
            }
            ((ViewGroup) h.meta.getParent()).removeAllViews();      // the length sits between the buttons and play
            h.meta.setGravity(android.view.Gravity.END);
            h.meta.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            h.actions.addView(h.meta, Ui.margins(a, Ui.weight(1), 4, 0, 10, 0));
            h.play = Ui.icon(a, R.drawable.ic_play_arrow_fill, 36, Ui.BG);
            int p = Ui.dp(a, 6);
            h.play.setPadding(p, p, p, p);
            h.play.setBackground(Ui.round(a, Ui.TEXT, 18));
            FrameTouch box = new FrameTouch(a);
            box.addView(h.play, new android.widget.FrameLayout.LayoutParams(Ui.dp(a, 36), Ui.dp(a, 36), android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.END));
            h.actions.addView(box, new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48)));
        }
        final Library lib = new Library(a);
        ImageView q = (ImageView) h.actions.getChildAt(0), d = (ImageView) h.actions.getChildAt(1), more = (ImageView) h.actions.getChildAt(2);
        Ui.setIcon(q, queued ? R.drawable.ic_playlist_add_check : R.drawable.ic_playlist_add, queued ? Ui.ACCENT : Ui.SUBTLE, queued ? "Remove from Up Next" : "Add to Up Next");
        q.setOnClickListener(v -> { Menus.toggleQueue(a, e); changed.run(); });
        boolean busy = dl == Downloads.RUNNING || dl == Downloads.QUEUED;
        Ui.setIcon(d, dl == Downloads.DONE ? R.drawable.ic_arrow_circle_down_fill : busy ? R.drawable.ic_downloading : R.drawable.ic_download,
                dl == Downloads.DONE ? Ui.GREEN : busy ? Ui.ACCENT : Ui.SUBTLE, dl == Downloads.DONE ? "Downloaded. Tap to delete" : busy ? "Downloading. Tap to cancel" : "Download");
        d.setOnClickListener(v -> { Menus.toggleDownload(a, e); changed.run(); });
        Ui.setIcon(more, R.drawable.ic_more_vert, Ui.SUBTLE, "More options");
        more.setOnClickListener(v -> Menus.episode(a, e, changed));
        final boolean on = isPlaying(e);
        Ui.setIcon(h.play, on ? R.drawable.ic_pause_fill : R.drawable.ic_play_arrow_fill, Ui.BG, null);
        View box = (View) h.play.getParent();
        box.setContentDescription(on ? "Pause" : "Play");
        box.setOnClickListener(v -> { if (isCurrent(e)) toggle(a); else play(a, e); });
    }

    /** Touch target around the small play circle. */
    private static final class FrameTouch extends android.widget.FrameLayout {
        FrameTouch(Activity a) { super(a); setClickable(true); }
    }

    /** Grey placeholder rows while a list loads. */
    static LinearLayout skeleton(Activity a, int rows, boolean art) {
        LinearLayout box = Ui.vertical(a);
        for (int i = 0; i < rows; i++) {
            LinearLayout r = Ui.horizontal(a);
            r.setPadding(Ui.edge(a), Ui.dp(a, 10), Ui.edge(a), Ui.dp(a, 10));
            if (art) { View v = new View(a); v.setBackground(Ui.round(a, Ui.CARD, 6)); r.addView(v, Ui.margins(a, new LinearLayout.LayoutParams(Ui.dp(a, 56), Ui.dp(a, 56)), 0, 0, 12, 0)); }
            LinearLayout t = Ui.vertical(a);
            for (int j = 0; j < (art ? 2 : 3); j++) {
                View v = new View(a);
                v.setBackground(Ui.round(a, Ui.CARD, 5));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, j == 0 ? 220 : j == 1 ? 160 : 90), Ui.dp(a, j == 0 ? 14 : 11));
                lp.topMargin = Ui.dp(a, j == 0 ? 0 : 9);
                t.addView(v, lp);
            }
            r.addView(t, Ui.weight(1));
            box.addView(r, Ui.matchWrap());
        }
        android.animation.ObjectAnimator o = android.animation.ObjectAnimator.ofFloat(box, "alpha", 1f, 0.45f);
        o.setDuration(750);
        o.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        o.setRepeatCount(12);
        o.start();
        box.setContentDescription("Loading");
        return box;
    }
}
