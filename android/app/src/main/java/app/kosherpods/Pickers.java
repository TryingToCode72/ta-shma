package app.kosherpods;

import android.app.Activity;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Shared choosers: speed, sleep timer, seconds. */
final class Pickers {
    interface FloatPick { void pick(float v); }

    interface IntPick { void pick(int v); }

    static String speed(float s) {
        String t = String.format(Locale.US, "%.2f", s);
        while (t.endsWith("0")) t = t.substring(0, t.length() - 1);
        if (t.endsWith(".")) t = t.substring(0, t.length() - 1);
        return t + "\u00d7";
    }

    /** Common speeds: the chips, and what key 0 steps through. */
    static final float[] QUICK = {0.8f, 1f, 1.25f, 1.5f, 1.75f, 2f};

    /** Big value with - and +, and common speeds below. Applies as you go. With reset, offers the default speed (0). */
    static void speed(final Activity a, String title, float current, boolean reset, final FloatPick cb) {
        final float[] v = {current};
        LinearLayout box = Ui.vertical(a);
        LinearLayout step = Ui.horizontal(a);
        step.setGravity(Gravity.CENTER);
        final TextView big = Ui.text(a, speed(current), 34, Ui.TEXT, Ui.BOLD);
        Ui.centered(big);
        big.setMinWidth(Ui.dp(a, 130));
        final float[] common = QUICK;
        big.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        final TextView[] chips = new TextView[common.length];
        final FloatPick set = x -> {
            v[0] = Math.round(Math.max(0.5f, Math.min(3f, x)) * 20) / 20f;
            big.setText(speed(v[0]));
            for (int i = 0; i < chips.length; i++) Ui.setChip(chips[i], Math.abs(common[i] - v[0]) < 0.01f);
            cb.pick(v[0]);
        };
        android.view.View minus = Ui.iconButton(a, R.drawable.ic_remove, "Slower", v1 -> set.pick(v[0] - 0.1f));
        android.view.View plus = Ui.iconButton(a, R.drawable.ic_add, "Faster", v1 -> set.pick(v[0] + 0.1f));
        if (Ui.tiny(a)) for (android.view.View b : new android.view.View[]{minus, plus}) b.setMinimumWidth(Ui.touch(a, 58));
        minus.setBackground(Ui.round(a, Ui.CARD_HI, 24));
        plus.setBackground(Ui.round(a, Ui.CARD_HI, 24));
        step.addView(minus);
        step.addView(big);
        step.addView(plus);
        box.addView(step, Ui.matchWrap());
        final Sheet s = new Sheet(a).title(title);
        final int per = Ui.compact(a) ? 3 : 6;
        LinearLayout row = null;
        for (int i = 0; i < common.length; i++) {
            if (i % per == 0) box.addView(row = Ui.horizontal(a), Ui.margins(a, Ui.matchWrap(), 0, i == 0 ? 10 : 0, 0, 0));
            final float c = common[i];
            chips[i] = Ui.chip(a, speed(c), Math.abs(c - current) < 0.01f, v1 -> set.pick(c));
            chips[i].setPadding(0, 0, 0, 0);
            Ui.keyed(chips[i], i + 1);
            s.key(i + 1, chips[i]);
            row.addView(chips[i], Ui.margins(a, Ui.weight(1), 3, 1, 3, 1));
        }
        s.view(box);
        if (reset) s.numbered(7).row(R.drawable.ic_replay, "Use the default speed", () -> cb.pick(0));
        s.focus(plus).show();
    }

    static final int ADD_FIVE = -5;

    /** cb gets ADD_FIVE, or minutes, 0 for off, -1 for the end of this episode. */
    static void sleep(Activity a, String running, final IntPick cb) {
        final Sheet s = new Sheet(a).title(running.isEmpty() ? "Sleep timer" : "Sleep timer: " + running);
        LinearLayout box = Ui.vertical(a);
        final int[] mins = {5, 10, 15, 20, 30, 45, 60, 90};
        android.view.View thirty = null;
        final int per = a.getResources().getConfiguration().fontScale >= 1.3f ? 2 : Ui.tiny(a) ? 3 : 4;
        for (int i = 0; i < mins.length; i += per) {
            LinearLayout row = Ui.horizontal(a);
            for (int j = i; j < i + per; j++) {
                if (j >= mins.length) { row.addView(new android.view.View(a), Ui.margins(a, Ui.weight(1), 3, 1, 3, 1)); continue; }
                final int m = mins[j];
                TextView c = Ui.chip(a, m < 60 ? m + " min" : m == 60 ? "1 hr" : "1\u00bd hr", false, v -> { s.dismiss(); cb.pick(m); });
                c.setPadding(0, 0, 0, 0);
                if (Ui.tiny(a)) c.setMinHeight(Ui.touch(a, 50));
                c.setContentDescription(m + " minutes");
                Ui.keyed(c, j + 1);
                s.key(j + 1, c);
                row.addView(c, Ui.margins(a, Ui.weight(1), 3, 1, 3, 1));
                if (m == 30) thirty = c;
            }
            box.addView(row, Ui.matchWrap());
        }
        if (!running.isEmpty()) s.numbered(0).row(R.drawable.ic_close, "Turn off timer", () -> cb.pick(0));
        if (running.contains(":")) s.row(R.drawable.ic_add, "Add 5 minutes", () -> cb.pick(ADD_FIVE));
        s.numbered(9).row(R.drawable.ic_skip_next_fill, "End of this episode", () -> cb.pick(-1));
        s.view(box);
        if (running.isEmpty() && thirty != null) s.focus(thirty);
        s.show();
    }

    static String seconds(int s) { return s == 0 ? "Off" : s < 60 ? s + " seconds" : (s / 60) + " min" + (s % 60 != 0 ? " " + s % 60 + " sec" : ""); }

    static void seconds(Activity a, String title, int current, int[] options, final IntPick cb) {
        Sheet s = new Sheet(a).title(title);
        for (final int o : options) s.row(0, seconds(o), null, o == current, () -> cb.pick(o));
        s.show();
    }
}
