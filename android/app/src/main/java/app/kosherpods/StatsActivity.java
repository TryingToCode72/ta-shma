package app.kosherpods;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Listening time: the week, the month and the shows heard most. Kept on this phone only. */
public class StatsActivity extends Base {
    private LinearLayout box;

    @Override protected int tab() { return NavBar.LIBRARY; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout page = Ui.vertical(this);
        page.setBackground(Tint.header(0xFF3F4FA3, 0.6f, Ui.dp(this, 230)));
        page.addView(topBar("Your listening"), Ui.matchWrap());
        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        sc.setFocusable(false);
        box = Ui.vertical(this);
        box.setPadding(0, 0, 0, Ui.dp(this, 24));
        sc.addView(box);
        page.addView(sc, Ui.fill());
        frame(page, true, !Ui.compact(this));
    }

    @Override protected void onResume() { super.onResume(); fill(); box.post(this::focusHome); }

    private void fill() {
        box.removeAllViews();
        View w = week(this, lib);
        if (w != null) { w.setFocusable(true); w.setForeground(Ui.focus(this, 10)); box.addView(w, Ui.margins(this, Ui.matchWrap(), Ui.compact(this) ? 14 : 16, 4, Ui.compact(this) ? 14 : 16, 0)); }
        int[] days = lib.listening(62);
        int today = Calendar.getInstance().get(Calendar.DAY_OF_MONTH), month = 0, streak = 0;
        for (int i = 0; i < today; i++) month += days[days.length - 1 - i];
        for (int i = days.length - 1 - (days[days.length - 1] < 60 ? 1 : 0); i >= 0 && days[i] >= 60; i--) streak++;
        final String[][] facts = {{month < 60 ? "0 min" : Ui.length(month * 1000L), "this month"}, {String.valueOf(lib.finishedThisMonth()), "finished"}, {String.valueOf(streak), streak == 1 ? "day in a row" : "days in a row"}};
        LinearLayout row = Ui.horizontal(this);
        for (String[] f : facts) {
            LinearLayout c = Ui.vertical(this);
            c.setBackground(Ui.round(this, Ui.CARD, 10));
            c.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12));
            c.addView(Ui.lines(Ui.text(this, f[0], 17, Ui.TEXT, Ui.BOLD), 1));
            c.addView(Ui.lines(Ui.text(this, f[1], 12, Ui.SUBTLE, Ui.REGULAR), 2), Ui.margins(this, Ui.matchWrap(), 0, 4, 0, 0));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            row.addView(c, Ui.margins(this, lp, 4, 0, 4, 0));
        }
        box.addView(row, Ui.margins(this, Ui.matchWrap(), Ui.compact(this) ? 10 : 12, 12, Ui.compact(this) ? 10 : 12, 0));

        List<Map.Entry<String, Integer>> top = new ArrayList<>(lib.monthByShow().entrySet());
        Collections.sort(top, (x, y) -> y.getValue() - x.getValue());
        boolean head = false;
        int n = 0;
        for (final Map.Entry<String, Integer> e : top) {
            Show s = store.find("https://" + e.getKey());
            if (s == null || e.getValue() < 60 || n >= 10) continue;
            if (!head) { head = true; box.addView(Shelf.header(this, "Heard most this month", null, null), Shelf.gapAbove(this)); }
            n++;
            View r = Rows.show(this, null, s, Ui.length(e.getValue() * 1000L), v -> Rows.open(this, s), this::fill);
            ((Rows.Holder) r.getTag()).more.setVisibility(View.GONE);
            box.addView(r);
        }
        if (w == null && !head) box.addView(Ui.message(this, R.drawable.ic_bar_chart, "Nothing to show yet", "Listen for a few minutes and your week appears here.", null, null));
    }

    /** Bars for the last seven days, like Spotify's weekly listening. Null when there was next to none. */
    static LinearLayout week(Activity a, Library lib) {
        int[] w = lib.listeningWeek();
        int total = 0, max = 1;
        for (int s : w) { total += s; max = Math.max(max, s); }
        if (total < 60) return null;
        LinearLayout card = Ui.vertical(a);
        card.setBackground(Ui.round(a, Ui.CARD, 10));
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 12));
        card.addView(Ui.text(a, "Your week", 13, Ui.SUBTLE, Ui.MEDIUM));
        card.addView(Ui.text(a, Ui.length(total * 1000L) + " of listening", 20, Ui.TEXT, Ui.BOLD), Ui.margins(a, Ui.wrap(), 0, 4, 0, 10));
        LinearLayout bars = Ui.horizontal(a);
        bars.setGravity(Gravity.BOTTOM);
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, -6);
        String[] names = {"S", "M", "T", "W", "T", "F", "Sh"};
        for (int i = 0; i < 7; i++) {
            LinearLayout col = Ui.vertical(a);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            View b = new View(a);
            b.setBackground(Ui.round(a, i == 6 ? Ui.ACCENT : 0xFF5A6275, 4));
            col.addView(b, new LinearLayout.LayoutParams(Ui.dp(a, 18), Ui.dp(a, 4 + 52f * w[i] / max)));
            TextView d = Ui.text(a, names[c.get(Calendar.DAY_OF_WEEK) - 1], 12, i == 6 ? Ui.TEXT : Ui.SUBTLE, Ui.MEDIUM);
            col.addView(d, Ui.margins(a, Ui.wrap(), 0, 6, 0, 0));
            bars.addView(col, Ui.weight(1));
            c.add(Calendar.DAY_OF_YEAR, 1);
        }
        card.addView(bars, Ui.matchWrap());
        card.setContentDescription("Your week: " + Ui.length(total * 1000L) + " of listening");
        return card;
    }
}
