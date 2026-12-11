package app.kosherpods;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;

import java.util.Locale;

/** Shared choosers: speed, sleep timer, seconds. */
final class Pickers {
    static final float[] SPEEDS = {0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1.0f, 1.1f, 1.2f, 1.3f, 1.4f, 1.5f, 1.6f, 1.7f, 1.8f, 1.9f, 2.0f, 2.25f, 2.5f, 2.75f, 3.0f};

    interface FloatPick { void pick(float v); }

    interface IntPick { void pick(int v); }

    static String speed(float s) {
        String t = String.format(Locale.US, "%.2f", s);
        while (t.endsWith("0")) t = t.substring(0, t.length() - 1);
        if (t.endsWith(".")) t += "0";
        return t + "×";
    }

    /** extraFirst: e.g. "Use default" mapped to 0. */
    static void speed(Activity a, String title, float current, String extraFirst, final FloatPick cb) {
        final int off = extraFirst != null ? 1 : 0;
        String[] items = new String[SPEEDS.length + off];
        int sel = -1;
        if (extraFirst != null) { items[0] = extraFirst; if (current <= 0) sel = 0; }
        for (int i = 0; i < SPEEDS.length; i++) {
            items[i + off] = speed(SPEEDS[i]);
            if (Math.abs(SPEEDS[i] - current) < 0.01f) sel = i + off;
        }
        new AlertDialog.Builder(a).setTitle(title)
                .setSingleChoiceItems(items, sel, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        d.dismiss();
                        cb.pick(w < off ? 0f : SPEEDS[w - off]);
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    static void sleep(Activity a, final IntPick cb) {
        final int[] mins = {0, 5, 10, 15, 30, 45, 60, 90, -1};
        String[] items = {"Off", "5 minutes", "10 minutes", "15 minutes", "30 minutes", "45 minutes", "1 hour", "1½ hours", "End of episode"};
        new AlertDialog.Builder(a).setTitle("Sleep timer")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { cb.pick(mins[w]); }
                }).show();
    }

    static void seconds(Activity a, String title, int current, int[] options, final IntPick cb) {
        final int[] opts = options;
        String[] items = new String[opts.length];
        int sel = -1;
        for (int i = 0; i < opts.length; i++) {
            items[i] = opts[i] == 0 ? "Off" : opts[i] < 60 ? opts[i] + " seconds" : (opts[i] / 60) + " min" + (opts[i] % 60 != 0 ? " " + opts[i] % 60 + " s" : "");
            if (opts[i] == current) sel = i;
        }
        new AlertDialog.Builder(a).setTitle(title)
                .setSingleChoiceItems(items, sel, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { d.dismiss(); cb.pick(opts[w]); }
                }).setNegativeButton("Cancel", null).show();
    }
}
