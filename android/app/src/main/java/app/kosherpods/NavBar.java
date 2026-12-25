package app.kosherpods;

import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Home, Browse, Library. On keypad phones each tab shows the number key that opens it. */
final class NavBar extends LinearLayout {
    static final int HOME = 0, BROWSE = 1, LIBRARY = 2;
    private static final String[] NAMES = {"Home", "Browse", "Library"};
    private static final int[] OFF = {R.drawable.ic_home, R.drawable.ic_search, R.drawable.ic_library_music};
    private static final int[] ON = {R.drawable.ic_home_fill, R.drawable.ic_search_fill, R.drawable.ic_library_music_fill};
    private final ImageView[] icons = new ImageView[3];
    private final TextView[] labels = new TextView[3];
    private final LinearLayout[] tabs = new LinearLayout[3];

    NavBar(final Base a, int current) {
        super(a);
        setOrientation(HORIZONTAL);
        boolean small = Ui.compact(a);
        for (int i = 0; i < 3; i++) {
            final int n = i;
            LinearLayout t = small ? Ui.horizontal(a) : Ui.vertical(a);
            t.setGravity(Gravity.CENTER);
            t.setMinimumHeight(small ? Ui.touch(a, 44) : Ui.dp(a, 58));
            icons[i] = Ui.icon(a, OFF[i], small ? 20 : 24, Ui.SUBTLE);
            t.addView(icons[i]);
            labels[i] = Ui.text(a, NAMES[i], 12, Ui.SUBTLE, Ui.MEDIUM);
            labels[i].setMaxLines(1);
            if (small) Ui.cap(labels[i], 1.15f);          // three tabs side by side have no room for more
            if (small && Ui.keypad(a)) {
                TextView key = Ui.keycap(a, String.valueOf(i + 1));
                t.addView(key, Ui.margins(a, (LinearLayout.LayoutParams) key.getLayoutParams(), 6, 0, 0, 0));
            }
            t.addView(labels[i], small ? Ui.margins(a, Ui.wrap(), 6, 0, 0, 0) : Ui.margins(a, Ui.wrap(), 0, 4, 0, 0));
            t.setContentDescription(NAMES[i]);
            Ui.asButton(t);
            Ui.tap(t, 12, v -> a.goTab(n, false));
            tabs[i] = t;
            addView(t, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, 1));
        }
        select(current);
    }

    @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo i) {
        super.onInitializeAccessibilityNodeInfo(i);
        i.setCollectionInfo(android.view.accessibility.AccessibilityNodeInfo.CollectionInfo.obtain(1, 3, false, android.view.accessibility.AccessibilityNodeInfo.CollectionInfo.SELECTION_MODE_SINGLE));
    }

    void select(int current) {
        for (int i = 0; i < 3; i++) {
            boolean on = i == current;
            Ui.setIcon(icons[i], on ? ON[i] : OFF[i], on ? Ui.TEXT : Ui.SUBTLE, null);
            labels[i].setTextColor(on ? Ui.TEXT : Ui.SUBTLE);
            tabs[i].setSelected(on);
        }
    }
}
