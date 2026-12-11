package app.kosherpods;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/** Programmatic UI helpers (no XML layouts). */
final class Ui {
    static final int BG = 0xFF0B0D12;
    static final int CARD = 0xFF161A22;
    static final int CARD_HI = 0xFF202633;
    static final int ACCENT = 0xFFFFB020;
    static final int GREEN = 0xFF34D399;
    static final int TEXT = 0xFFF5F6F8;
    static final int SUBTLE = 0xFF8A91A3;

    /** Rounded solid background. */
    static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    /** A rounded card container with inner padding. */
    static LinearLayout card(Context c, boolean vertical) {
        LinearLayout l = vertical ? vertical(c, 0) : horizontal(c);
        l.setBackground(round(c, CARD, 18));
        int p = dp(c, 14);
        l.setPadding(p, p, p, p);
        return l;
    }

    /** Margins used around cards in lists. */
    static void cardMargins(Context c, View card) {
        android.widget.AbsListView.LayoutParams lp = new android.widget.AbsListView.LayoutParams(
                android.widget.AbsListView.LayoutParams.MATCH_PARENT, android.widget.AbsListView.LayoutParams.WRAP_CONTENT);
        card.setLayoutParams(lp);
    }

    /** Wraps a card so list rows get side and bottom spacing. */
    static LinearLayout rowFrame(Context c, View inner) {
        LinearLayout f = vertical(c, 0);
        f.setPadding(dp(c, 14), dp(c, 5), dp(c, 14), dp(c, 5));
        f.addView(inner, matchWrap());
        return f;
    }

    /** Small rounded label, e.g. "FOLLOWING". */
    static TextView pill(Context c, String s, int fg, int bg) {
        TextView t = text(c, s, 11, fg, true);
        t.setLetterSpacing(0.08f);
        t.setBackground(round(c, bg, 20));
        t.setPadding(dp(c, 8), dp(c, 3), dp(c, 8), dp(c, 3));
        return t;
    }

    /** Big bold screen heading. */
    static TextView heading(Context c, String s) {
        TextView t = text(c, s, 32, TEXT, true);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        t.setLetterSpacing(-0.02f);
        return t;
    }

    /** Small all-caps section label. */
    static TextView label(Context c, String s) {
        TextView t = text(c, s.toUpperCase(java.util.Locale.ROOT), 12, SUBTLE, true);
        t.setLetterSpacing(0.1f);
        return t;
    }

    /** Dark rounded input. */
    static EditText field(Context c, String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(SUBTLE);
        e.setTextColor(TEXT);
        e.setSingleLine(true);
        e.setBackground(focusable(c, CARD, 14));
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15 * Math.max(0.8f, k(c)));
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        return e;
    }

    /** Clips a view (e.g. artwork) to rounded corners. */
    static void roundCorners(Context c, View v, float radiusDp) {
        final float r = dp(c, radiusDp);
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        v.setClipToOutline(true);
    }

    /** True on small keypad phones such as the Qin F21 (about 240-320dp wide). */
    static boolean compact(Context c) {
        if (c.getResources().getConfiguration().smallestScreenWidthDp < 360) return true;
        return inches(c) < 3.6f; // keypad phone set to max resolution / small density still counts
    }

    /** Physical diagonal in inches (the F21 is 2.8"), or 99 when the panel reports nonsense dpi. */
    static float inches(Context c) {
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        if (m.xdpi < 60 || m.ydpi < 60) return 99f;
        double w = m.widthPixels / (double) m.xdpi, h = m.heightPixels / (double) m.ydpi;
        return (float) Math.sqrt(w * w + h * h);
    }

    /** Layout scale: everything shrinks on small screens so cards and art still fit. */
    static float k(Context c) {
        int w = c.getResources().getConfiguration().smallestScreenWidthDp;
        if (w <= 0 || w >= 360) return 1f;
        return Math.max(0.68f, w / 360f);
    }

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v * k(c), c.getResources().getDisplayMetrics());
    }

    /** True if the phone has a physical keypad / D-pad. */
    static boolean keypad(Context c) {
        android.content.res.Configuration cf = c.getResources().getConfiguration();
        return cf.navigation == android.content.res.Configuration.NAVIGATION_DPAD
                || cf.keyboard == android.content.res.Configuration.KEYBOARD_12KEY;
    }

    /** Highlight drawn over the focused list row (D-pad), inset to sit on the card. */
    static android.graphics.drawable.Drawable rowSelector(Context c) {
        GradientDrawable ring = new GradientDrawable();
        ring.setColor(0x1FFFB020);
        ring.setStroke(dp(c, 2), ACCENT);
        ring.setCornerRadius(dp(c, 18));
        android.graphics.drawable.InsetDrawable inset = new android.graphics.drawable.InsetDrawable(ring, dp(c, 14), dp(c, 5), dp(c, 14), dp(c, 5));
        android.graphics.drawable.StateListDrawable sl = new android.graphics.drawable.StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused}, inset);
        sl.addState(new int[]{android.R.attr.state_pressed}, inset);
        sl.addState(new int[]{android.R.attr.state_selected}, inset);
        sl.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
        return sl;
    }

    /** Background that shows an amber ring when the view has D-pad focus. */
    static android.graphics.drawable.Drawable focusable(Context c, int color, float radiusDp) {
        GradientDrawable on = round(c, color, radiusDp);
        on.setStroke(dp(c, 2), color == ACCENT ? TEXT : ACCENT);
        android.graphics.drawable.StateListDrawable sl = new android.graphics.drawable.StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused}, on);
        sl.addState(new int[]{android.R.attr.state_pressed}, on);
        sl.addState(new int[]{}, round(c, color, radiusDp));
        return sl;
    }

    /** Standard list setup: no dividers, focus ring for keypad use. */
    static void styleList(Context c, android.widget.ListView l) {
        l.setDivider(null);
        l.setSelector(rowSelector(c));
        l.setDrawSelectorOnTop(true);
        l.setItemsCanFocus(false);
        l.setClipToPadding(false);
        l.setScrollingCacheEnabled(false);
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * Math.max(0.8f, k(c)));
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static Button button(Context c, String label) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(TEXT);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setStateListAnimator(null);
        b.setBackground(focusable(c, CARD_HI, 22));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14 * Math.max(0.8f, k(c)));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
        return b;
    }

    static Button primary(Context c, String label) {
        Button b = button(c, label);
        b.setBackground(focusable(c, ACCENT, 22));
        b.setTextColor(0xFF111111);
        b.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
        return b;
    }

    static LinearLayout vertical(Context c, int padDp) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, padDp);
        l.setPadding(p, p, p, p);
        return l;
    }

    static LinearLayout horizontal(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, w);
    }

    static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(0x14FFFFFF);
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        return v;
    }

    static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_LONG).show();
    }

    static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, sec);
        return String.format(Locale.US, "%d:%02d", m, sec);
    }

    static void confirm(Activity a, String title, String msg, String yes, final Runnable onYes) {
        new AlertDialog.Builder(a).setTitle(title).setMessage(msg)
                .setPositiveButton(yes, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { onYes.run(); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** Runs the action now if no PIN is set, otherwise only after the correct PIN is entered. */
    static void withPin(final Activity a, final Runnable action) {
        final Store store = new Store(a);
        if (!store.hasPin()) { action.run(); return; }
        final EditText in = new EditText(a);
        in.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        in.setHint("PIN");
        LinearLayout box = vertical(a, 20);
        box.addView(in);
        new AlertDialog.Builder(a).setTitle("Enter PIN")
                .setMessage("Changing the allowed list needs the PIN.")
                .setView(box)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if (store.checkPin(in.getText().toString())) action.run();
                        else toast(a, "Wrong PIN");
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }
}
