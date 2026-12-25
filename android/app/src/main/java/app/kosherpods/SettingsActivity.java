package app.kosherpods;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Every option in one place: playback, downloads, notifications, the allowed list and the PIN. */
public class SettingsActivity extends Base {
    private static final int[] SKIPS = {5, 10, 15, 20, 30, 45, 60, 90, 120};
    private LinearLayout box;
    private ScrollView scroll;

    interface Flag { void set(boolean on); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout page = Ui.vertical(this);
        page.addView(topBar("Settings"), Ui.matchWrap());
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        box = Ui.vertical(this);
        box.setPadding(0, 0, 0, Ui.dp(this, 24));
        scroll.addView(box);
        page.addView(scroll, Ui.fill());
        frame(page, true, !Ui.compact(this));
    }

    @Override protected int tab() { return NavBar.LIBRARY; }

    @Override protected void onResume() { super.onResume(); fill(); }

    private void fill() {
        View f = box.getFocusedChild();
        final int focus = f == null ? 1 : box.indexOfChild(f), y = scroll.getScrollY();
        box.removeAllViews();
        head("Playback");
        value(R.drawable.ic_speed, "Default speed", Pickers.speed(lib.defaultSpeed()), () -> Pickers.speed(this, "Default speed", lib.defaultSpeed(), false, v -> { lib.setDefaultSpeed(v); fillSoon(); }));
        value(R.drawable.ic_replay, "Skip back", lib.skipBackSec() + " sec", () -> Pickers.seconds(this, "Skip back", lib.skipBackSec(), SKIPS, v -> { lib.setSkipBackSec(v); fill(); }));
        value(R.drawable.ic_forward_media, "Skip ahead", lib.skipFwdSec() + " sec", () -> Pickers.seconds(this, "Skip ahead", lib.skipFwdSec(), SKIPS, v -> { lib.setSkipFwdSec(v); fill(); }));
        flag(R.drawable.ic_playlist_play, "Autoplay Up Next", "Start the next queued episode by itself", lib.autoPlayNext(), lib::setAutoPlayNext);
        flag(R.drawable.ic_podcasts, "Keep playing the show", "When Up Next is empty, go on to the show's next episode", lib.keepPlaying(), lib::setKeepPlaying);
        flag(R.drawable.ic_skip_next_fill, "Next button skips ahead", "On a headset or in the car. Off: goes to the next episode", lib.nextButtonSkips(), lib::setNextButtonSkips);
        flag(R.drawable.ic_graphic_eq, "Trim silence", "Shorten long pauses", lib.trimSilence(), on -> { PlayerService s = PlayerService.get(); if (s != null) s.setTrimSilence(on); else lib.setTrimSilence(on); });
        flag(R.drawable.ic_volume_up, "Volume boost", "Make quiet recordings louder", lib.boost(), on -> { PlayerService s = PlayerService.get(); if (s != null) s.setBoost(on); else lib.setBoost(on); });
        head("Downloads");
        flag(R.drawable.ic_wifi, "Wi-Fi only", "Don't use mobile data for downloads", lib.wifiOnly(), lib::setWifiOnly);
        flag(R.drawable.ic_delete, "Delete when played", "Frees up space. Saved episodes stay", lib.deleteWhenPlayed(), lib::setDeleteWhenPlayed);
        head("Shows");
        flag(R.drawable.ic_notifications, "New episode alerts", "For the shows you follow", lib.newEpisodeAlerts(), lib::setNewEpisodeAlerts);
        value(R.drawable.ic_schedule, "Check for new episodes", every(lib.checkHours()), () -> {
            Sheet s = new Sheet(this).title("Check for new episodes");
            for (final int h : new int[]{1, 2, 4, 12}) s.row(0, every(h), null, h == lib.checkHours(), () -> { lib.setCheckHours(h); Feeds.schedule(this); fill(); });
            s.show();
        });
        flag(R.drawable.ic_visibility_off, "Hide played episodes", "Show pages open on Unplayed", lib.hidePlayed(), lib::setHidePlayed);
        head("Allowed list");
        long t = store.lastSync();
        value(R.drawable.ic_sync, "Update list now", t == 0 ? "Never updated" : store.shows().size() + " shows \u00b7 " + android.text.format.DateUtils.getRelativeTimeSpanString(t), this::sync);
        value(R.drawable.ic_add_circle, "Add a show", null, () -> Ui.withPin(this, () -> AddShowActivity.open(this)));
        value(R.drawable.ic_lock, "PIN lock", store.hasPin() ? "On" : "Off", () -> startActivity(new Intent(this, PinActivity.class)));
        if (Ui.keypad(this)) {
            head("Keypad");
            TextView k = Ui.text(this, "1 Home  \u00b7  2 Browse  \u00b7  3 Library\n5 play or pause  \u00b7  0 open player  \u00b7  9 Up Next\n\u2217 search  \u00b7  # update list  \u00b7  Menu options\n4 / 6 page up or down (in Up Next: move an episode)\n7 remove from a list  \u00b7  8 undo\nHold OK for more about a show or episode\n\nIn the player: 4 / 6 skip, hold for chapters\n1 / 3 two minutes  \u00b7  2 or 0 speed  \u00b7  7 sleep timer\n8 volume boost  \u00b7  \u2217 trim silence  \u00b7  # chapters", 14, Ui.SUBTLE, Ui.REGULAR);
            k.setLineSpacing(0, 1.35f);
            k.setPadding(Ui.edge(this), 0, Ui.edge(this), 0);
            k.setFocusable(true);
            k.setForeground(Ui.focus(this, 8));
            box.addView(k);
        }
        String ver = "";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        TextView v = Ui.text(this, "Ta Shma " + ver, 12, Ui.SUBTLE, Ui.REGULAR);
        v.setPadding(Ui.edge(this), Ui.dp(this, 24), 0, 0);
        box.addView(v);
        scroll.post(() -> { scroll.scrollTo(0, y); View n = box.getChildAt(focus); if (n != null && !n.isInTouchMode()) n.requestFocus(); });
    }

    private static String every(int h) { return h == 1 ? "Every hour" : "Every " + h + " hours"; }

    /** The speed sheet reports every step; refresh once it settles. */
    private final Runnable refill = this::fill;
    private void fillSoon() { box.removeCallbacks(refill); box.postDelayed(refill, 300); }

    private void head(String s) {
        TextView t = Ui.text(this, s, 14, Ui.SUBTLE, Ui.BOLD);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        t.setPadding(Ui.edge(this), Ui.dp(this, box.getChildCount() == 0 ? 6 : 20), Ui.edge(this), Ui.dp(this, 6));
        box.addView(t);
    }

    private LinearLayout line(int icon, String label, String sub) {
        LinearLayout l = Ui.horizontal(this);
        l.setMinimumHeight(Ui.dp(this, sub != null ? 64 : 56));
        l.setPadding(Ui.edge(this), Ui.dp(this, 7), Ui.edge(this), Ui.dp(this, 7));
        ImageView i = Ui.icon(this, icon, 22, Ui.SUBTLE);
        l.addView(i);
        LinearLayout t = Ui.vertical(this);
        t.addView(Ui.lines(Ui.text(this, label, 16, Ui.TEXT, Ui.MEDIUM), 1));
        if (sub != null) t.addView(Ui.lines(Ui.text(this, sub, 13, Ui.SUBTLE, Ui.REGULAR), 2), Ui.margins(this, Ui.matchWrap(), 0, 3, 0, 0));
        l.addView(t, Ui.margins(this, Ui.weight(1), 16, 0, 10, 0));
        box.addView(l, Ui.matchWrap());
        return l;
    }

    private void value(int icon, String label, String value, Runnable r) {
        boolean longer = value != null && value.length() > 9;
        LinearLayout l = line(icon, label, longer ? value : null);
        if (value != null && !longer) l.addView(Ui.text(this, value, 14, Ui.SUBTLE, Ui.MEDIUM));
        l.setContentDescription(label + (value == null ? "" : ", " + value));
        Ui.asButton(Ui.tap(l, 10, v -> r.run()));
    }

    private void flag(int icon, String label, String sub, boolean on, final Flag set) {
        LinearLayout l = line(icon, label, sub);
        final Ui.Toggle s = new Ui.Toggle(this, on);
        l.addView(s);
        l.setContentDescription(label + ". " + sub);
        Ui.tap(l, 10, v -> { s.set(!s.on()); set.set(s.on()); });
        l.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo i) {
                super.onInitializeAccessibilityNodeInfo(host, i);
                i.setClassName("android.widget.Switch");
                i.setCheckable(true);
                i.setChecked(s.on());
            }
        });
    }

    private void sync() { updateList(); }

    @Override protected void updateList() {
        Ui.toast(this, "Checking for new shows\u2026");
        Net.async(() -> Sync.run(this), (n, e) -> {
            if (isFinishing()) return;
            Ui.toast(this, e != null ? "Couldn't update the list. Check your connection." : "List updated: " + Ui.count(n, "show"));
            PlayerService.dropIfNotAllowed();
            fill();
        });
    }
}
