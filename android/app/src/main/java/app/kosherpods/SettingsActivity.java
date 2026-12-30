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
        scroll = new Ui.Page(this);
        box = Ui.vertical(this);
        box.setPadding(0, 0, 0, Ui.dp(this, 24));
        scroll.addView(box);
        page.addView(scroll, Ui.fill());
        frame(page, true, !Ui.compact(this));
        if (b == null && getIntent().getBooleanExtra("restore", false)) Ui.withPin(this, () -> pickFile(false));
    }

    @Override protected int tab() { return NavBar.LIBRARY; }

    @Override protected void onResume() { super.onResume(); fill(); }

    private void fill() {
        View f = box.getFocusedChild();
        final int focus = f == null ? 1 : box.indexOfChild(f), y = scroll.getScrollY();
        box.removeAllViews();
        head("Playback");
        value(R.drawable.ic_speed, "Default speed", Pickers.speed(lib.defaultSpeed()), () -> Pickers.speed(this, "Default speed", lib.defaultSpeed(), false, v -> {
            lib.setDefaultSpeed(v);
            PlayerService s = PlayerService.get();
            if (s != null && s.show() != null && lib.showSpeed(s.show().feedUrl) <= 0) s.setSpeed(v);
            fillSoon();
        }));
        value(R.drawable.ic_replay, "Skip back", lib.skipBackSec() + " sec", () -> Pickers.seconds(this, "Skip back", lib.skipBackSec(), SKIPS, v -> { lib.setSkipBackSec(v); fill(); }));
        value(R.drawable.ic_forward_media, "Skip ahead", lib.skipFwdSec() + " sec", () -> Pickers.seconds(this, "Skip ahead", lib.skipFwdSec(), SKIPS, v -> { lib.setSkipFwdSec(v); fill(); }));
        flag(R.drawable.ic_playlist_play, "Autoplay Up Next", "Start the next queued episode by itself", lib.autoPlayNext(), lib::setAutoPlayNext);
        flag(R.drawable.ic_podcasts, "Keep playing the show", "When Up Next is empty, go on to the show's next episode", lib.keepPlaying(), lib::setKeepPlaying);
        flag(R.drawable.ic_skip_next_fill, "Next button skips ahead", "On a headset or in the car. Off: goes to the next episode", lib.nextButtonSkips(), lib::setNextButtonSkips);
        flag(R.drawable.ic_history, "Step back after a break", "Resume a few seconds earlier, to pick up the thread", lib.stepBack(), lib::setStepBack);
        flag(R.drawable.ic_graphic_eq, "Trim silence", "Shorten long pauses. The player sets it for one show", lib.trimSilence(), on -> { lib.setTrimSilence(on); PlayerService s = PlayerService.get(); if (s != null) s.settle(); });
        flag(R.drawable.ic_volume_up, "Volume boost", "Make quiet recordings louder. The player sets it for one show", lib.boost(), on -> { lib.setBoost(on); PlayerService s = PlayerService.get(); if (s != null) s.settle(); });
        if (!Awake.allowed(this)) value(Awake.limited(this) ? R.drawable.ic_error : R.drawable.ic_bolt, "Play with the screen off",
                Awake.limited(this) ? "This phone's battery settings may stop Ta Shma in the background. Choose this to change them" : "If playing stops by itself, choose this to let Ta Shma run in the background", () -> Awake.allow(this));
        head("Downloads and data");
        flag(R.drawable.ic_wifi, "Wi-Fi only", "Don't use mobile data for downloads", lib.wifiOnly(), on -> { lib.setWifiOnly(on); Downloads.requeue(this); });
        flag(R.drawable.ic_signal, "Play on mobile data", "Off: away from Wi-Fi only downloads play", lib.streamMobile(), on -> { lib.setStreamMobile(on); PlayerService.mobileChanged(); });
        flag(R.drawable.ic_downloading, "Download new episodes", "From every show you follow. The newest 3 of each are kept", lib.autoDownloadAll(), lib::setAutoDownloadAll);
        flag(R.drawable.ic_playlist_play, "Download Up Next", "So what comes next plays without a connection", lib.downloadQueue(), on -> { lib.setDownloadQueue(on); Downloads.queue(this); });
        flag(R.drawable.ic_delete, "Delete when played", "Frees up space. Saved episodes stay", lib.deleteWhenPlayed(), lib::setDeleteWhenPlayed);
        head("Shows");
        flag(R.drawable.ic_notifications, "New episode alerts", "For the shows you follow", lib.newEpisodeAlerts(), lib::setNewEpisodeAlerts);
        if (lib.newEpisodeAlerts() && !Ui.canNotify(this)) value(R.drawable.ic_error, "Alerts are blocked", "This phone doesn't let Ta Shma show them. Choose this to allow it", () -> Ui.allowNotify(this));
        value(R.drawable.ic_schedule, "Check for new episodes", every(lib.checkHours()), () -> {
            Sheet s = new Sheet(this).title("Check for new episodes");
            for (final int h : new int[]{1, 2, 4, 12}) s.row(0, every(h), null, h == lib.checkHours(), () -> { lib.setCheckHours(h); Feeds.schedule(this); fill(); });
            s.show();
        });
        flag(R.drawable.ic_visibility_off, "Hide played episodes", "Show pages open on Unplayed", lib.hidePlayed(), lib::setHidePlayed);
        value(R.drawable.ic_bar_chart, "Your listening", "This week and month, and the shows you hear most", () -> startActivity(new Intent(this, StatsActivity.class)));
        head("Moving to another phone");
        value(R.drawable.ic_upload, "Save a backup file", "Follows, places, playlists and settings", () -> pickFile(true));
        value(R.drawable.ic_restore, "Restore from a file", "Adds to what is on this phone. Settings are replaced", () -> Ui.withPin(this, () -> pickFile(false)));
        value(R.drawable.ic_inventory_2, "Import from Pocket Casts", "Shows, places, Up Next and playlists", () -> startActivity(new Intent(this, ImportActivity.class)));
        head("Allowed list");
        long t = store.lastSync();
        value(R.drawable.ic_sync, "Update list now", t == 0 ? "Never updated" : store.shows().size() + " shows \u00b7 " + android.text.format.DateUtils.getRelativeTimeSpanString(t), this::sync);
        value(R.drawable.ic_add_circle, "Add a show", null, () -> Ui.withPin(this, () -> AddShowActivity.open(this)));
        value(R.drawable.ic_lock, "PIN lock", store.hasPin() ? "On" : "Off", () -> startActivity(new Intent(this, PinActivity.class)));
        head("App updates");
        final Update.Release up = Update.ready(this);
        long seen = Update.lastCheck(this);
        if (up != null) value(R.drawable.ic_download, "Update to " + up.name, Update.busy ? "Installing\u2026" : up.megabytes() + " \u00b7 You have " + Update.installed(this), () -> Update.offer(this, up));
        else value(R.drawable.ic_download, "Check for app update", seen == 0 ? "You have " + Update.installed(this) : "You have the newest \u00b7 Checked " + android.text.format.DateUtils.getRelativeTimeSpanString(seen), this::checkApp);
        flag(R.drawable.ic_notifications, "Tell me about updates", "Looks for a new version twice a day", Update.alerts(this), on -> Update.setAlerts(this, on));
        if (!Ui.keypad(this)) {
            head("Quick ways");
            TextView k = Ui.text(this, "Swipe an episode to the right: add it to Up Next\nHold an episode or a show: everything you can do with it\nSwipe the bar at the bottom sideways: skip\nHold \u2261 in Up Next: move an episode\nHold a skip button in the player: two minutes\nPull the player down: close it", 14, Ui.SUBTLE, Ui.REGULAR);
            k.setLineSpacing(0, 1.35f);
            k.setPadding(Ui.edge(this), 0, Ui.edge(this), 0);
            box.addView(k);
        }
        if (Ui.keypad(this)) {
            head("Keypad");
            TextView k = Ui.text(this, "1 Home  \u00b7  2 Browse  \u00b7  3 Library\n5 play or pause  \u00b7  0 open player  \u00b7  9 Up Next\n\u2217 search  \u00b7  # update list  \u00b7  Menu options\n4 / 6 page up or down, hold for top or end\n(in Up Next they move an episode)\n7 remove from a list  \u00b7  8 undo\nHold 9 to add an episode to Up Next\nMenu or \u25b8 for more about a show or episode\n\nIn the player: 4 / 6 skip, hold for chapters\n1 / 3 two minutes  \u00b7  2 speed  \u00b7  0 close  \u00b7  7 sleep timer\n8 volume boost  \u00b7  \u2217 trim silence  \u00b7  # chapters", 14, Ui.SUBTLE, Ui.REGULAR);
            k.setLineSpacing(0, 1.35f);
            k.setPadding(Ui.edge(this), 0, Ui.edge(this), 0);
            k.setFocusable(true);
            k.setForeground(Ui.focus(this, 8));
            box.addView(k);
        }
        TextView v = Ui.text(this, "Ta Shma " + Update.installed(this), 12, Ui.SUBTLE, Ui.REGULAR);
        v.setPadding(Ui.edge(this), Ui.dp(this, 24), 0, 0);
        box.addView(v);
        scroll.post(() -> { scroll.scrollTo(0, y); View n = box.getChildAt(focus); if (n != null && !n.isInTouchMode()) n.requestFocus(); });
    }

    private void pickFile(boolean save) {
        Intent i = new Intent(save ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(save ? "application/json" : "*/*");
        if (save) i.putExtra(Intent.EXTRA_TITLE, "ta-shma-backup.json");
        try { startActivityForResult(i, save ? 1 : 2); } catch (android.content.ActivityNotFoundException e) { Ui.toast(this, "This phone has no file picker"); }
    }

    @Override protected void onActivityResult(final int what, int result, Intent d) {
        super.onActivityResult(what, result, d);
        if (result != RESULT_OK || d == null || d.getData() == null) return;
        final android.net.Uri u = d.getData();
        Net.async(() -> {
            if (what == 1) {
                try (java.io.OutputStream o = getContentResolver().openOutputStream(u)) { o.write(Backup.save(this)); }
                return 0;
            }
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) { return Backup.restore(this, Net.readAll(in)); }
        }, (n, e) -> {
            if (isFinishing()) return;
            Ui.toast(this, e != null ? what == 1 ? "Couldn't save the file" : "That file isn't a Ta Shma backup" : what == 1 ? "Backup saved" : "Restored. Following " + Ui.count(n, "show"));
            fill();
        });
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
        l.setMinimumHeight(Math.max(Ui.dp(this, sub != null ? 64 : 56), Ui.touch(this, 44)));
        l.setPadding(Ui.edge(this), Ui.dp(this, 7), Ui.edge(this), Ui.dp(this, 7));
        ImageView i = Ui.icon(this, icon, 22, Ui.SUBTLE);
        l.addView(i);
        LinearLayout t = Ui.vertical(this);
        t.addView(Ui.lines(Ui.text(this, label, 16, Ui.TEXT, Ui.MEDIUM), 2));
        if (sub != null) t.addView(Ui.lines(Ui.text(this, sub, 13, Ui.SUBTLE, Ui.REGULAR), Ui.tiny(this) || getResources().getConfiguration().fontScale >= 1.15f ? 5 : 2), Ui.margins(this, Ui.matchWrap(), 0, 3, 0, 0));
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

    private void checkApp() {
        Ui.toast(this, "Looking for a new version\u2026");
        Net.async(() -> Update.check(this), (r, e) -> {
            if (isFinishing()) return;
            fill();
            if (r != null) Update.offer(this, r);
            else Ui.toast(this, e != null ? "Couldn't check. Try again when you're online." : "You have the newest version");
        });
    }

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
