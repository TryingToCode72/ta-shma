package app.kosherpods;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInstaller;
import android.os.Build;

import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * New versions of the app itself. Every GitHub release carries update.json (scripts/update_json.py), which says what
 * it is. The APK only ever comes from this app's own releases, and Android refuses one signed with another key.
 */
public final class Update extends BroadcastReceiver {
    private static final long EVERY_MS = 12L * 60 * 60 * 1000;
    private static final String CHANNEL = "app_updates", STATUS = "app.kosherpods.INSTALL_STATUS";
    private static final int READY = 997, DONE = 998;

    /** One release. */
    static final class Release {
        final int code;
        final long size;
        final String name, tag, sha256, notes;

        Release(String json) throws Exception {
            JSONObject o = new JSONObject(json);
            code = o.getInt("code");
            name = o.getString("name");
            tag = o.getString("tag");
            sha256 = o.getString("sha256");
            size = o.optLong("size");
            notes = o.optString("notes", "").trim();
            if (!tag.matches("[A-Za-z0-9.-]+")) throw new IOException("Bad release tag");
        }

        String megabytes() { return String.format(Locale.US, "%.1f MB", size / 1e6); }
    }

    /** An update is being fetched or handed to Android. */
    static volatile boolean busy;
    private static boolean wasPlaying, looking;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("kosherpods_update", Context.MODE_PRIVATE); }

    static boolean alerts(Context c) { return prefs(c).getBoolean("alerts", true); }
    static void setAlerts(Context c, boolean on) { prefs(c).edit().putBoolean("alerts", on).apply(); }
    static long lastCheck(Context c) { return prefs(c).getLong("checked", 0); }

    static String installed(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { return ""; }
    }

    @SuppressWarnings("deprecation")
    private static int code(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode; } catch (Exception e) { return Integer.MAX_VALUE; }
    }

    /** Time to look by itself. Never in debug builds, which no release can replace. */
    static boolean due(Context c) {
        long gone = System.currentTimeMillis() - lastCheck(c);
        return alerts(c) && (c.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0 && (gone < 0 || gone > EVERY_MS);
    }

    /** The newer version found last time, or null. */
    static Release ready(Context c) {
        String s = prefs(c).getString("release", null);
        if (s == null) return null;
        try {
            Release r = new Release(s);
            return r.code > code(c) ? r : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Blocking. Returns the newer version, or null if this is the newest. */
    static Release check(Context c) throws Exception {
        String json;
        try {
            json = new String(Net.get(Config.RELEASES_URL + "/latest/download/update.json"), "UTF-8");
            new Release(json);
        } catch (IOException e) {
            if (!"HTTP 404".equals(e.getMessage())) throw e;
            json = null;                                // the newest release is from before the app could update itself
        }
        prefs(c).edit().putString("release", json).putLong("checked", System.currentTimeMillis()).apply();
        return ready(c);
    }

    // ---- telling the listener ----

    /** Looks if it is time to. */
    static void look(Context c, final Runnable then) {
        if (looking) return;
        if (!due(c)) { then.run(); return; }
        looking = true;
        final Context app = c.getApplicationContext();
        Net.async(() -> check(app), (r, e) -> { looking = false; then.run(); });
    }

    /** Offers each new version by itself only once. */
    static void offerOnce(Activity a) {
        Release r = ready(a);
        if (r != null && !busy && alerts(a) && prefs(a).getInt("offered", 0) < r.code) offer(a, r);
    }

    static void offer(final Activity a, final Release r) {
        prefs(a).edit().putInt("offered", r.code).apply();
        ((NotificationManager) a.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(READY);
        Sheet s = new Sheet(a).title("Update to Ta Shma " + r.name);
        if (!r.notes.isEmpty()) s.message(r.notes);
        s.message(r.megabytes() + ". Playing stops while it installs. Your shows, places and downloads stay.")
                .action("Update", () -> install(a, r)).show();
    }

    /** From the background check: one notification for each version. */
    static void checkInBackground(Context c) {
        if (!due(c)) return;
        try {
            Release r = check(c);
            if (r == null || prefs(c).getInt("notified", 0) >= r.code || prefs(c).getInt("offered", 0) >= r.code) return;
            prefs(c).edit().putInt("notified", r.code).apply();
            notify(c, READY, "Ta Shma " + r.name + " is ready", "Choose this to update the app", new Intent(c, MainActivity.class).putExtra("go", "update"));
        } catch (Exception ignored) {                   // next time
        }
    }

    @SuppressWarnings("deprecation")
    private static void notify(Context c, int id, String title, String text, Intent open) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        boolean channels = Build.VERSION.SDK_INT >= 26;
        if (channels) nm.createNotificationChannel(new android.app.NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT));
        Notification.Builder b = channels ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);
        nm.notify(id, b.setSmallIcon(R.drawable.ic_podcasts).setColor(Ui.ACCENT).setAutoCancel(true).setContentTitle(title).setContentText(text)
                .setContentIntent(PendingIntent.getActivity(c, id, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
    }

    // ---- installing ----

    static void install(Activity a, final Release r) {
        if (busy) return;
        busy = true;
        final Context app = a.getApplicationContext();
        Ui.toast(a, "Downloading the update\u2026");
        Net.async(() -> {
            byte[] apk = Net.get(Config.RELEASES_URL + "/download/" + r.tag + "/TaShma.apk");
            if (!r.sha256.equalsIgnoreCase(sha256(apk))) throw new IOException("Damaged download");
            return stage(app, apk);
        }, (session, e) -> {
            if (e != null) {
                busy = false;
                prefs(app).edit().remove("offered").apply();        // offer it again next time
                Ui.toast(a.isFinishing() ? app : a, "Couldn't download the update. Check your connection and free space.");
                return;
            }
            PlayerService p = PlayerService.get();
            wasPlaying = p != null && p.isPlaying();
            if (wasPlaying && (Base.front || Build.VERSION.SDK_INT >= 31)) p.pause();                  // also keeps the place
            prefs(app).edit().putInt("installing", r.code).commit();        // the app may be stopped at any moment from here on
            try (PackageInstaller.Session s = app.getPackageManager().getPackageInstaller().openSession(session)) {
                Intent i = new Intent(app, Update.class).setAction(STATUS);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);     // Android fills in the outcome
                s.commit(PendingIntent.getBroadcast(app, READY, i, flags).getIntentSender());
            } catch (Exception x) {
                failed(app, "Couldn't install the update");
            }
        });
    }

    /** Hands the APK to Android. Returns the install session. */
    private static int stage(Context c, byte[] apk) throws IOException {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        for (PackageInstaller.SessionInfo old : pi.getMySessions()) try { pi.abandonSession(old.getSessionId()); } catch (RuntimeException ignored) { }
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());        // nothing but this app can be installed
        p.setSize(apk.length);
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);      // they already chose Update
        int id = pi.createSession(p);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (OutputStream o = s.openWrite("TaShma.apk", 0, apk.length)) {
                o.write(apk);
                s.fsync(o);
            }
        } catch (IOException | RuntimeException e) {
            pi.abandonSession(id);
            throw e;
        }
        return id;
    }

    private static String sha256(byte[] data) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(data)) sb.append(String.format(Locale.ROOT, "%02x", b));
        return sb.toString();
    }

    private static void failed(Context c, String why) {
        busy = false;
        prefs(c).edit().remove("installing").apply();
        PlayerService p = PlayerService.get();
        if (wasPlaying && p != null) p.keepGoing();
        wasPlaying = false;
        if (why != null) Ui.toast(c, why);
    }

    @SuppressWarnings("deprecation")
    @Override public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) { replaced(c); return; }
        if (!STATUS.equals(i.getAction())) return;
        switch (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            case PackageInstaller.STATUS_PENDING_USER_ACTION:       // Android asks; the first time also to allow Ta Shma to install
                busy = false;
                Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (!Base.front && Build.VERSION.SDK_INT >= 29) {       // Android lets nothing open by itself while another app is in front
                    notify(c, READY, "The update is ready", "Choose this to install it", ask);
                    PlayerService p = PlayerService.get();
                    if (wasPlaying && p != null && !p.isPlaying()) p.keepGoing();
                    wasPlaying = false;
                    return;
                }
                try { c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (RuntimeException e) { failed(c, "This phone doesn't let apps install updates"); }
                return;
            case PackageInstaller.STATUS_SUCCESS: busy = false; return;
            case PackageInstaller.STATUS_FAILURE_ABORTED: failed(c, null); return;
            case PackageInstaller.STATUS_FAILURE_STORAGE: failed(c, "Not enough free space for the update"); return;
            case PackageInstaller.STATUS_FAILURE_BLOCKED: failed(c, "This phone doesn't let apps install updates"); return;
            default: failed(c, "Android refused the update. The version you have still works.");
        }
    }

    /** The first thing the new version does. Android doesn't let it open itself. */
    private static void replaced(Context c) {
        boolean ours = prefs(c).getInt("installing", 0) > 0;
        prefs(c).edit().remove("installing").remove("release").apply();
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(READY);
        try { Feeds.schedule(c); } catch (RuntimeException ignored) { }
        if (ours) notify(c, DONE, "Ta Shma was updated", "Now " + installed(c) + ". Choose this to open it", new Intent(c, MainActivity.class));
    }
}
