package app.kosherpods;

import android.content.Context;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Up Next: what's playing, then the queue. Drag the handles, or press 4 / 6 on a keypad, to reorder. */
public class QueueActivity extends Base {
    static final int COLOR = 0xFF25767A;
    private DragList list;
    private Rows.Adapter<Episode> adapter;
    private LinearLayout nowBox;
    private FrameLayout holder;
    private View empty;
    private TextView count, clear;
    private String shownNow = "";

    /** ListView whose rows can be dragged by the handle at the right edge. */
    private final class DragList extends Rows.Steady {
        private int from = -1;
        private View lifted;

        DragList(Context c) { super(c); }

        private int handle() { return Ui.touch(getContext(), 48) + Ui.dp(getContext(), 6); }        // the column of the handles, with the margin beside it

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    removeCallbacks(grab);
                    downY = e.getY();
                    at = e.getX() > getWidth() - handle() ? pointToPosition((int) e.getX(), (int) e.getY()) - getHeaderViewsCount() : -1;
                    from = -1;
                    drop();
                    if (super.onInterceptTouchEvent(e)) return true;              // still rolling: this touch only stops it
                    if (at >= 0 && at < adapter.items.size()) postDelayed(grab, 140);
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (from >= 0) return true;
                    if (Math.abs(e.getY() - downY) > android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop()) removeCallbacks(grab);       // scrolling with the thumb at the edge
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(grab);
                    if (from >= 0) { from = -1; drop(); return true; }              // picked up and put down again
                    break;
                default: break;
            }
            return super.onInterceptTouchEvent(e);
        }

        // a row being swiped keeps the finger to itself
        @Override public void requestDisallowInterceptTouchEvent(boolean no) { if (no) removeCallbacks(grab); super.requestDisallowInterceptTouchEvent(no); }

        private float downY;
        private int at = -1;
        /** A moment's hold picks the row up. */
        private final Runnable grab = () -> {
            if (at < 0 || at >= adapter.items.size()) return;
            from = at;
            was = lib.queue();
            View v = getChildAt(from + getHeaderViewsCount() - getFirstVisiblePosition());
            if (v != null) { v.cancelLongPress(); v.setPressed(false); }
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            lift();
        };
        private List<Episode> was;

        private void lift() {
            drop();
            View v = getChildAt(from + getHeaderViewsCount() - getFirstVisiblePosition());
            if (v != null) { lifted = v; v.setBackgroundColor(Ui.CARD_HI); }
        }

        private void drop() { if (lifted != null) lifted.setBackground(null); lifted = null; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (from < 0) { removeCallbacks(grab); return super.onTouchEvent(e); }
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_MOVE: {
                    int y = (int) e.getY(), edge = Ui.dp(getContext(), 40);
                    if (y < edge) smoothScrollBy(-edge / 2, 40);
                    else if (y > getHeight() - edge) smoothScrollBy(edge / 2, 40);
                    int p = pointToPosition(getWidth() / 2, y) - getHeaderViewsCount();
                    if (p >= 0 && p < adapter.items.size() && p != from) {
                        drop();
                        adapter.items.add(p, adapter.items.remove(from));
                        from = p;
                        adapter.notifyDataSetChanged();
                        post(this::lift);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    from = -1;
                    drop();
                    // only the order comes from the screen: an episode that started playing meanwhile stays out
                    List<Episode> live = lib.queue(), out = new ArrayList<>();
                    for (Episode x : adapter.items) for (Episode y : live) if (y.audioUrl.equals(x.audioUrl)) out.add(y);
                    for (Episode y : live) if (!out.contains(y)) out.add(y);
                    boolean same = out.size() == live.size();
                    for (int i = 0; same && i < out.size(); i++) same = out.get(i).audioUrl.equals(live.get(i).audioUrl);
                    if (!same) lib.setQueue(out);
                    refresh();
                    if (!same) moved(was);
                    return true;
                default: return true;
            }
        }
    }

    @Override protected int tab() { return NavBar.LIBRARY; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout page = Ui.vertical(this);
        clear = Ui.textButton(this, "Clear", v -> clear());
        View more = Ui.iconButton(this, R.drawable.ic_more_vert, "More options", v -> menu());
        page.addView(Ui.tiny(this) ? topBar("Up Next", more) : topBar("Up Next", clear, more), Ui.matchWrap());        // the smallest screen has it in the menu, away from a slip of the thumb
        holder = new FrameLayout(this);
        list = new DragList(this);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setItemsCanFocus(true);
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dp(this, 16));
        LinearLayout h = Ui.vertical(this);
        nowBox = Ui.vertical(this);
        h.addView(nowBox, Ui.matchWrap());
        count = Ui.lines(Ui.text(this, "", 13, 0xFFD5D9E2, Ui.MEDIUM), 1);
        count.setPadding(Ui.edge(this), Ui.dp(this, 12), Ui.edge(this), Ui.dp(this, 6));
        h.addView(count);
        list.addHeaderView(h, null, false);
        adapter = new Rows.Adapter<Episode>() {
            @Override View row(View convert, final Episode e, final int pos) {
                View v = Rows.episode(QueueActivity.this, convert, e, true, null, () -> refresh());
                ImageView grip = ((Rows.Holder) v.getTag()).more;
                Ui.setIcon(grip, R.drawable.ic_drag_handle, Ui.SUBTLE, "Drag to move");
                grip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);      // hold for Move up and Move down
                grip.setFocusable(false);
                grip.setOnClickListener(x -> more(e));          // a tap that was meant to drag must not start the episode
                ((Rows.Holder) v.getTag()).icon2.setVisibility(View.GONE);
                v.setOnClickListener(x -> play(e));
                Rows.swipe(v, R.drawable.ic_remove, () -> remove(e));
                v.setOnLongClickListener(x -> { more(e); return true; });
                v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                    @Override public void onInitializeAccessibilityNodeInfo(View h, android.view.accessibility.AccessibilityNodeInfo i) {
                        super.onInitializeAccessibilityNodeInfo(h, i);
                        i.setClassName("android.widget.Button");
                        if (pos > 0) i.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.a11y_up, "Move up"));
                        if (pos < adapter.items.size() - 1) i.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.a11y_down, "Move down"));
                        i.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.a11y_queue, "Remove from Up Next"));
                    }
                    @Override public boolean performAccessibilityAction(View h, int action, Bundle b) {
                        if (action == R.id.a11y_up || action == R.id.a11y_down) { move(pos, action == R.id.a11y_up ? pos - 1 : pos + 1); return true; }
                        if (action == R.id.a11y_queue) { remove(e); return true; }
                        return super.performAccessibilityAction(h, action, b);
                    }
                });
                return v;
            }
            @Override String id(Episode e) { return e.audioUrl; }
        };
        list.setAdapter(adapter);
        holder.addView(list);
        page.addView(holder, Ui.fill());
        page.setBackground(Tint.header(COLOR, 0.6f, Ui.dp(this, 230)));
        frame(page, true, !Ui.compact(this));
        refresh();
        list.requestFocus();
    }

    private void play(Episode e) { Rows.play(this, e); }

    private void more(final Episode e) {
        final int pos = adapter.items.indexOf(e);
        Sheet s = new Sheet(this).header(e.art(), e.title, e.showTitle)
                .numbered(1).row(R.drawable.ic_play_arrow_fill, "Play now", () -> play(e));
        // the same key does the same wherever the episode stands
        if (pos > 0) s.numbered(2).row(R.drawable.ic_vertical_align_top, "Move to top", () -> { List<Episode> before = lib.queue(); lib.enqueue(e, true); refresh(); moved(before); });
        if (pos > 0) s.numbered(4).row(R.drawable.ic_keyboard_arrow_up, "Move up", () -> move(pos, pos - 1));
        if (pos >= 0 && pos < adapter.items.size() - 1) s.numbered(6).row(R.drawable.ic_keyboard_arrow_down, "Move down", () -> move(pos, pos + 1));
        s.numbered(7).row(R.drawable.ic_remove, "Remove from Up Next", () -> remove(e))
                .numbered(9).row(R.drawable.ic_more_horiz, "More", () -> Menus.episode(this, e, this::refresh)).show();
    }

    private boolean tipped;

    private void move(int from, int to) {
        if (to < 0 || to >= adapter.items.size()) return;
        List<Episode> before = lib.queue();
        lib.move(adapter.items.get(from).audioUrl, adapter.items.get(to).audioUrl, to > from);
        refresh();
        list.announceForAccessibility("Moved to " + (to + 1) + " of " + adapter.items.size());
        Ui.follow(list, to + list.getHeaderViewsCount());
        moved(before);
    }

    private List<Episode> start;
    private long movedAt;

    /** Several moves one after the other are undone together. */
    private void moved(List<Episode> before) {
        long now = android.os.SystemClock.uptimeMillis();
        if (start == null || now - movedAt > 5000) start = before;
        movedAt = now;
        final Runnable back = lib.undoer(start);
        Ui.snack(this, "Moved", "Undo", () -> { start = null; back.run(); refresh(); });
    }

    private void remove(final Episode e) {
        final List<Episode> before = lib.queue();
        start = null;
        lib.dequeue(e.audioUrl);
        refresh();
        final Runnable back = lib.undoer(before);
        Ui.snack(this, "Removed from Up Next", "Undo", () -> { back.run(); refresh(); });
    }

    @Override protected void menu() {
        new Sheet(this).title("Up Next")
                .row(R.drawable.ic_download, "Download all", () -> Downloads.startAll(this, new ArrayList<>(adapter.items), (n, e) -> { if (isFinishing()) return; refresh(); Ui.toast(this, "Downloading " + Ui.count(n == null ? 0 : n, "episode")); }))
                .row(R.drawable.ic_downloading, "Always download Up Next", lib.downloadQueue() ? "On" : "Off", false, () -> {
                    lib.setDownloadQueue(!lib.downloadQueue());
                    Downloads.queue(this);
                    Ui.toast(this, lib.downloadQueue() ? "Episodes in Up Next will download by themselves" : "Off");
                })
                .row(R.drawable.ic_library_music, "Save as a playlist", () -> Ui.ask(this, "New playlist", "Name", "", "Save", name -> { lib.setPlaylist(lib.newPlaylist(name), new ArrayList<>(adapter.items)); Ui.toast(this, "Saved as " + name); }))
                .row(R.drawable.ic_delete, "Clear Up Next", this::clear).show();
    }

    private void clear() {
        final List<Episode> before = lib.queue();
        start = null;
        lib.setQueue(new ArrayList<>());
        refresh();
        final Runnable back = lib.undoer(before);
        Ui.snack(this, "Up Next cleared", "Undo", () -> { back.run(); refresh(); });
    }

    private void refresh() {
        if (list.from >= 0) return;             // mid-drag: catch up on release
        final boolean in = list.hasFocus() || clear.isFocused();         // hiding either sends the highlight to Back
        List<Episode> l = new ArrayList<>();
        for (Episode e : lib.queue()) if (store.isAllowed(e.feedUrl)) l.add(e);
        boolean same = l.size() == adapter.items.size();
        for (int i = 0; same && i < l.size(); i++) same = l.get(i).audioUrl.equals(adapter.items.get(i).audioUrl);
        if (same) adapter.rebind(list); else adapter.set(l);
        long total = 0;
        for (Episode e : l) total += Math.max(0, e.durationMs() - store.position(e.audioUrl));
        count.setText(l.isEmpty() ? "" : "Next \u00b7 " + Ui.count(l.size(), "episode") + (total > 0 ? " \u00b7 " + Ui.length(total) : ""));
        if (l.size() > 1 && Ui.keypad(this) && !list.isInTouchMode() && !tipped) { tipped = true; list.postDelayed(() -> Ui.tip(this, "queue", "4 and 6 move an episode, 7 takes it out", 3), 600); }
        if (l.size() > 1 && !Ui.keypad(this) && !tipped) { tipped = true; list.postDelayed(() -> Ui.tip(this, "queuetouch", "Hold \u2261 to move one, swipe right to take it out", 2), 900); }
        clear.setVisibility(l.isEmpty() ? View.GONE : View.VISIBLE);

        PlayerService p = PlayerService.get();
        final Episode now = p == null ? null : p.episode();
        String key = now == null ? "" : now.audioUrl + p.isPlaying();
        boolean moved = !key.equals(shownNow);
        if (moved) {
            shownNow = key;
            nowBox.removeAllViews();
            if (now != null && !Ui.compact(this)) {              // on the small screen the bar at the bottom says it
                TextView t = Ui.text(this, "Now playing", 13, Ui.SUBTLE, Ui.MEDIUM);
                t.setPadding(Ui.edge(this), Ui.dp(this, 4), Ui.edge(this), Ui.dp(this, 2));
                nowBox.addView(t);
                nowBox.addView(Rows.episode(this, null, now, true, null, this::refresh));
            }
        }
        // a list with nothing in it would still take the keypad's highlight, and show none
        list.setVisibility(l.isEmpty() && nowBox.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        list.setFocusable(!l.isEmpty() || nowBox.getChildCount() > 0);
        if (l.isEmpty() && empty != null && !moved) return;
        boolean had = empty != null && empty.hasFocus();
        if (empty != null) { holder.removeView(empty); empty = null; if (had && !l.isEmpty()) list.requestFocus(); }
        if (l.isEmpty()) {
            empty = Ui.message(this, R.drawable.ic_queue_music, "Nothing up next", "Choose \u201cAdd to Up Next\u201d on any episode and it will play after this one.",
                    "Find episodes", v -> goTab(NavBar.HOME, false));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2);
            lp.topMargin = now == null || Ui.compact(this) ? 0 : Ui.dp(this, 100);
            holder.addView(empty, lp);
            final View e = empty;
            holder.post(() -> { if (!holder.isInTouchMode() && e == empty && (getCurrentFocus() == null || getCurrentFocus() == list || !getCurrentFocus().isShown() || had || in)) e.requestFocus(View.FOCUS_DOWN); });
        }
    }

    @Override public void onStateChanged() { refresh(); }

    @Override protected void onResume() { super.onResume(); refresh(); }

    private int focused() {
        View v = list.getFocusedChild();
        int p = v == null ? -1 : list.getPositionForView(v) - list.getHeaderViewsCount();
        return p >= 0 && p < adapter.items.size() ? p : -1;
    }

    /** Keypad: 4 / 6 move the highlighted episode up / down, 7 removes it. */
    @Override public boolean onKeyDown(int code, KeyEvent ev) {
        final int p = focused();
        if (p >= 0) {
            int to = code == KeyEvent.KEYCODE_4 ? p - 1 : code == KeyEvent.KEYCODE_6 ? p + 1 : -1;
            if (to >= 0 && to < adapter.items.size()) {
                move(p, to);
                final int row = to + list.getHeaderViewsCount();
                list.post(() -> { View v = list.getChildAt(row - list.getFirstVisiblePosition()); if (v != null) v.requestFocus(); });
                return true;
            }
            if (code == KeyEvent.KEYCODE_7) { remove(adapter.items.get(p)); return true; }
        }
        return super.onKeyDown(code, ev);
    }
}
