package app.kosherpods;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Battery saving that stops the app while the screen is off. Notices when playing was cut short that way,
 * and takes the listener to the one switch that prevents it.
 */
final class Awake {
    private static final long WEEK = 7 * 24 * 3_600_000L;

    private Awake() { }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("kosherpods_awake", 0); }

    private static int boot(Context c) { return Settings.Global.getInt(c.getContentResolver(), "boot_count", 0); }

    /** Said every few seconds while something plays. */
    static void playing(Context c) {
        prefs(c).edit().putLong("at", SystemClock.elapsedRealtime()).putInt("boot", boot(c)).putString("version", Update.installed(c)).apply();
    }

    /** It stopped the way it should. */
    static void stopped(Context c) {
        SharedPreferences p = prefs(c);
        if (p.contains("at")) p.edit().remove("at").apply();
    }

    /** The app itself broke, which no switch on the phone prevents. */
    static void crashed(Context c) { prefs(c).edit().remove("at").commit(); }

    /** The listener limited the app in the phone's battery settings: Android then ends playing as soon as another app is in front. */
    static boolean limited(Context c) {
        return Build.VERSION.SDK_INT >= 28 && ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).isBackgroundRestricted();
    }

    static boolean allowed(Context c) {
        return !limited(c) && ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).isIgnoringBatteryOptimizations(c.getPackageName());
    }

    /** True once after the phone ended the app in the middle of an episode. Not after a restart or an update. */
    private static boolean cutShort(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains("at") || PlayerService.get() != null) return false;
        boolean cut = p.getInt("boot", -1) == boot(c) && Update.installed(c).equals(p.getString("version", ""));
        p.edit().remove("at").apply();
        return cut;
    }

    /** Asks at most once a week, and three times in all. Returns true if it asked. */
    static boolean offer(Activity a) {
        if (!cutShort(a) || allowed(a)) return false;
        SharedPreferences p = prefs(a);
        long gone = System.currentTimeMillis() - p.getLong("asked", 0);
        if (p.getInt("times", 0) >= 3 || gone >= 0 && gone < WEEK) return false;
        p.edit().putLong("asked", System.currentTimeMillis()).putInt("times", p.getInt("times", 0) + 1).apply();
        new Sheet(a).title("Did playing stop by itself?")
                .message("This phone closed Ta Shma while an episode was playing, probably to save battery. Your place was kept. "
                        + (limited(a) ? "Its battery settings limit Ta Shma in the background. Turn that off to keep playing with the screen off." : "Allow it to run in the background to keep playing with the screen off."))
                .action(limited(a) ? "Open settings" : "Allow", () -> allow(a)).show();
        return true;
    }

    @SuppressWarnings("BatteryLife")
    static void allow(Activity a) {
        Uri me = Uri.parse("package:" + a.getPackageName());
        if (!limited(a)) {
            try { a.startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, me)); return; } catch (RuntimeException ignored) { }       // some phones leave this question out
        }
        try { a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me)); }
        catch (RuntimeException e) { Ui.toast(a, "Look for Ta Shma under Battery in this phone's settings"); }
    }
}
