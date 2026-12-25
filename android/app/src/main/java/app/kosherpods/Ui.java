package app.kosherpods;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Design tokens and view helpers (the app has no XML layouts). */
final class Ui {
    /** The part heard, in lists: amber is for what plays now. */
    static final int HEARD = 0xCCFFFFFF;
    static final int BG = 0xFF0B0D12;
    static final int CARD = 0xFF171B24;
    static final int CARD_HI = 0xFF242A37;
    static final int ACCENT = 0xFFFFB020;
    static final int ON_ACCENT = 0xFF17120A;
    static final int GREEN = 0xFF4ADE9C;
    static final int RED = 0xFFFF7B72;
    static final int TEXT = 0xFFF5F6F8;
    static final int SUBTLE = 0xFFB1B8C6;

    static final int REGULAR = 400, MEDIUM = 500, BOLD = 700;
    private static final Typeface[] FONTS = new Typeface[3];

    /** Rubik: one design for both English and Hebrew titles. */
    static Typeface font(Context c, int weight) {
        int i = weight >= BOLD ? 2 : weight >= MEDIUM ? 1 : 0;
        if (FONTS[i] == null) {
            try {
                FONTS[i] = Typeface.createFromAsset(c.getApplicationContext().getAssets(),
                        i == 2 ? "rubik-700.ttf" : i == 1 ? "rubik-500.ttf" : "rubik-400.ttf");
            } catch (RuntimeException e) {
                FONTS[i] = i == 0 ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD;
            }
        }
        return FONTS[i];
    }

    // ---- screen size ----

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

    /**
     * The Unihertz Atom: 2.45", 240 pixels wide, and it says 120 dpi while there are 200 to the inch. Words would be nine
     * pixels high and buttons four millimetres, on a phone without keys. Read as 160 dpi they are a third larger.
     */
    static Context readable(Context c) {
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        if (Math.min(m.widthPixels, m.heightPixels) > 280 || m.densityDpi >= 160) return c;
        android.content.res.Configuration now = c.getResources().getConfiguration(), cf = new android.content.res.Configuration();
        cf.fontScale = now.fontScale;
        cf.densityDpi = 160;
        cf.screenWidthDp = now.screenWidthDp * m.densityDpi / 160;
        cf.screenHeightDp = now.screenHeightDp * m.densityDpi / 160;
        cf.smallestScreenWidthDp = now.smallestScreenWidthDp * m.densityDpi / 160;
        return c.createConfigurationContext(cf);
    }

    /** Smaller still than the F21: the Atom. Two columns of words don't fit there. */
    static boolean tiny(Context c) { int w = c.getResources().getConfiguration().smallestScreenWidthDp; return w > 0 && w < 280; }

    /** Layout scale: spacing and artwork shrink a little on small screens. */
    static float k(Context c) {
        int w = c.getResources().getConfiguration().smallestScreenWidthDp;
        if (w <= 0 || w >= 360) return 1f;
        return Math.max(0.68f, w / 360f);
    }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v * k(c), c.getResources().getDisplayMetrics()));
    }

    /** Side margin for every screen. */
    static int edge(Context c) { return dp(c, compact(c) ? 14 : 16); }

    private static Boolean keypadSeen;

    /** True if the phone has a physical keypad or D-pad, or one has been used in this app. */
    static boolean keypad(Context c) {
        if (keypadSeen == null) keypadSeen = c.getSharedPreferences("kosherpods_ui", 0).getBoolean("keypad", false);
        if (keypadSeen) return true;
        if (c.getSharedPreferences("kosherpods_ui", 0).getBoolean("touch", false)) return false;
        android.content.res.Configuration cf = c.getResources().getConfiguration();
        return cf.navigation == android.content.res.Configuration.NAVIGATION_DPAD
                || cf.keyboard == android.content.res.Configuration.KEYBOARD_12KEY;
    }

    static void sawKeypad(Context c) {
        if (Boolean.TRUE.equals(keypadSeen) || c.getSharedPreferences("kosherpods_ui", 0).getBoolean("touch", false)) return;      // the photo tour presses keys on phones that have none
        keypadSeen = true;
        c.getSharedPreferences("kosherpods_ui", 0).edit().putBoolean("keypad", true).apply();
    }

    // ---- shapes ----

    static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    /** White on touch only: a ripple also washes over focused views, which already have the ring. */
    private static final ColorStateList RIPPLE = new ColorStateList(
            new int[][]{{android.R.attr.state_pressed}, {android.R.attr.state_focused}, {}}, new int[]{0x33FFFFFF, 0, 0x33FFFFFF});

    /** Amber ring for the D-pad focus, plus a touch ripple. Goes in the foreground of anything clickable. */
    static Drawable focus(Context c, float radiusDp) {
        GradientDrawable ring = new GradientDrawable();
        ring.setColor(0);                                  // a tint would lie over the artwork too
        ring.setStroke(Math.max(3, dp(c, 2.5f)), ACCENT);
        ring.setCornerRadius(dp(c, radiusDp));
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused}, ring);
        sl.addState(new int[]{}, new ColorDrawable(0));
        return new LayerDrawable(new Drawable[]{sl,
                new RippleDrawable(RIPPLE, null, round(c, 0xFFFFFFFF, radiusDp))});
    }

    /** Makes any view behave as a button for touch, keypad and TalkBack. */
    static <T extends View> T tap(T v, float radiusDp, View.OnClickListener l) {
        v.setClickable(true);
        v.setFocusable(true);
        v.setForeground(focus(v.getContext(), radiusDp));
        v.setOnClickListener(l);
        return v;
    }

    /** The ring of a full-width row stops short of the screen's edges. */
    static void rowFocus(View v) {
        Context c = v.getContext();
        v.setForeground(new android.graphics.drawable.InsetDrawable(focus(c, 10), dp(c, 4), 1, dp(c, 4), 1));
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

    // ---- text ----

    static TextView text(Context c, String s, float sp, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size(c, sp));
        t.setTextColor(color);
        t.setTypeface(font(c, weight));
        t.setIncludeFontPadding(false);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);    // Hebrew titles line up with English ones
        return t;
    }

    /** Lets the system's large text make this at most max times bigger, where there is no room for more. */
    static TextView cap(TextView t, float max) {
        float big = t.getResources().getConfiguration().fontScale;
        if (big > max) t.setTextSize(TypedValue.COMPLEX_UNIT_PX, t.getTextSize() * max / big);
        return t;
    }

    /** Headlines shrink with the screen; small print never does. */
    static float size(Context c, float sp) {
        float s = sp * Math.max(0.85f, k(c));
        return Math.max(Math.min(sp, 12f), s);
    }

    static TextView lines(TextView t, int max) {
        if (max == 1) t.setSingleLine(true); else t.setMaxLines(max);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (max > 1) t.setLineSpacing(0, 1.12f);
        t.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);          // a cut-off title should use its lines to the end
        t.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        return t;
    }

    /** A title at size sp; at less where it would be cut off, and with even lines when all of it is there. */
    static void fit(TextView t, float sp, float less) { fit(t, sp, less, 0); }

    /** max: how many lines the smaller size may take, 0 for no more than before. */
    static void fit(final TextView t, final float sp, final float less, final int max) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size(t.getContext(), sp));
        t.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        t.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            private boolean tried;
            @Override public boolean onPreDraw() {
                android.text.Layout l = t.getLayout();
                if (l == null || t.getWidth() == 0 || t.isLayoutRequested()) return true;
                boolean cut = l.getLineCount() > 0 && l.getEllipsisCount(l.getLineCount() - 1) > 0;
                if (cut && !tried && less < sp) { tried = true; if (max > 0) t.setMaxLines(max); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size(t.getContext(), less)); return false; }
                if (t.getViewTreeObserver().isAlive()) t.getViewTreeObserver().removeOnPreDrawListener(this);
                if (cut || l.getLineCount() < 2) return true;
                t.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
                return false;
            }
        });
    }

    /** A page that dissolves under what is above it once it has been scrolled. */
    static class Page extends android.widget.ScrollView {
        Page(Context c) {
            super(c);
            setVerticalScrollBarEnabled(false);
            setFocusable(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
            setVerticalFadingEdgeEnabled(true);
            setFadingEdgeLength(dp(c, compact(c) ? 10 : 16));
        }

        @Override protected float getBottomFadingEdgeStrength() { return 0; }
    }

    /**
     * For buttons. Not setSingleLine: that lays centred text out on an endless line and scrolls to the middle of it,
     * and Android then draws the focus ring, which doesn't scroll along, far off the screen.
     */
    private static void oneLine(TextView t) {
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
    }

    static TextView centered(TextView t) {
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    static TextView heading(Context c, String s) {
        TextView t = text(c, s, tiny(c) ? 20 : compact(c) ? 24 : 28, TEXT, BOLD);
        t.setLetterSpacing(-0.015f);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        return cap(t, tiny(c) ? 1.15f : 1.35f);
    }

    static TextView section(Context c, String s) {
        TextView t = text(c, s, compact(c) ? 18 : 20, TEXT, BOLD);
        t.setLetterSpacing(-0.01f);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        if (tiny(c)) cap(t, 1.2f);
        return lines(t, 1);
    }

    static EditText field(Context c, String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(SUBTLE);
        e.setTextColor(TEXT);
        e.setTypeface(font(c, REGULAR));
        e.setSingleLine(true);
        e.setBackground(round(c, CARD_HI, 10));
        e.setForeground(focus(c, 10));
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, size(c, 16));
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        e.setMinHeight(touch(c, 44));
        if (android.os.Build.VERSION.SDK_INT >= 29) {                    // thin enough not to cover the first letter
            GradientDrawable cur = new GradientDrawable();
            cur.setColor(ACCENT);
            cur.setSize(Math.max(2, dp(c, 1.5f)), dp(c, 20));
            e.setTextCursorDrawable(cur);
        }
        return e;
    }

    /** A field with a magnifier and, once there is text in it, a button to clear it. */
    static FrameLayout searchBox(Context c, EditText e) {
        int side = dp(c, 44), v = dp(c, compact(c) ? 10 : 13), box = touch(c, compact(c) ? 42 : 48);
        e.setPadding(side, v, side, v);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        FrameLayout f = new FrameLayout(c);
        f.addView(e, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(dp(c, 22), dp(c, 22), Gravity.CENTER_VERTICAL);
        il.leftMargin = dp(c, 12);
        f.addView(icon(c, R.drawable.ic_search, 22, SUBTLE), il);
        final ImageView clear = iconButton(c, R.drawable.ic_close, "Clear search", 42, 20, SUBTLE, x -> { e.setText(""); e.requestFocus(); });
        clear.setVisibility(View.GONE);
        f.addView(clear, new FrameLayout.LayoutParams(box, box, Gravity.CENTER_VERTICAL | Gravity.END));
        e.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void afterTextChanged(android.text.Editable t) { clear.setVisibility(t.length() == 0 ? View.GONE : View.VISIBLE); }
        });
        return f;
    }

    // ---- controls ----

    static ImageView icon(Context c, int res, float sizeDp, int color) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(color));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int s = dp(c, sizeDp);
        v.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return v;
    }

    /** Round icon button. boxDp is the touch size; the glyph sits in the middle. */
    static ImageView iconButton(Context c, int res, String desc, float boxDp, float glyphDp, int color, View.OnClickListener l) {
        if (!compact(c)) boxDp = Math.max(boxDp, 48);
        ImageView v = icon(c, res, boxDp, color);
        int box = Math.max(dp(c, boxDp), touch(c, 44)), p = (box - dp(c, glyphDp)) / 2;
        v.setLayoutParams(new LinearLayout.LayoutParams(box, box));
        v.setPadding(p, p, p, p);
        v.setContentDescription(desc);
        tap(v, boxDp / 2, l);
        tooltip(v, desc);
        return v;
    }

    /** For an icon as tall as its row: it stays its own size when the row is low. */
    static ImageView upright(ImageView v, float glyphDp) {
        int p = (touch(v.getContext(), 48) - dp(v.getContext(), glyphDp)) / 2;
        v.setPadding(p, 0, p, 0);
        return v;
    }

    static ImageView iconButton(Context c, int res, String desc, View.OnClickListener l) {
        return iconButton(c, res, desc, 48, 24, TEXT, l);
    }

    private static void tooltip(View v, String s) { if (android.os.Build.VERSION.SDK_INT >= 26) v.setTooltipText(s); }

    static void setIcon(ImageView v, int res, int color, String desc) {
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(color));
        if (desc != null) v.setContentDescription(desc);
    }

    static TextView button(Context c, String label, View.OnClickListener l) { return pillButton(c, label, CARD_HI, TEXT, l); }

    static TextView primary(Context c, String label, View.OnClickListener l) { return pillButton(c, label, ACCENT, ON_ACCENT, l); }

    private static TextView pillButton(Context c, String label, int bg, int fg, View.OnClickListener l) {
        TextView b = text(c, label, 15, fg, BOLD);
        oneLine(centered(b));
        b.setBackground(round(c, bg, 34));
        b.setMinHeight(Math.max(dp(c, 44), touch(c, 44)));
        b.setPadding(dp(c, 20), 0, dp(c, 20), 0);
        tap(b, 24, l);
        b.setForeground(bg == ACCENT ? focusOn(c, 34) : focusOver(c, 34));
        return asButton(b);
    }

    /** The same in a smaller size, for beside a line of text. What can be touched is taller than what is drawn. */
    static TextView smallPrimary(Context c, int icon, String label, View.OnClickListener l) {
        TextView b = text(c, label, 14, ON_ACCENT, BOLD);
        oneLine(centered(b));
        int box = touch(c, 44), in = Math.max(0, (box - dp(c, 36)) / 2);
        b.setMinHeight(box);
        tap(b, 18, l);
        b.setBackground(new android.graphics.drawable.InsetDrawable(round(c, ACCENT, 18), 0, in, 0, in));
        b.setForeground(new android.graphics.drawable.InsetDrawable(focusOn(c, 18), 0, in, 0, in));
        b.setPadding(dp(c, 12), 0, dp(c, 16), 0);
        b.setText(withIcon(b, icon, label));
        b.setContentDescription(label);
        return asButton(b);
    }

    /** A label with a small glyph before it, for the main Play button. */
    static CharSequence withIcon(TextView t, int res, String label) {
        Drawable d = t.getContext().getDrawable(res).mutate();
        int s = dp(t.getContext(), res == R.drawable.ic_play_arrow_fill || res == R.drawable.ic_pause_fill ? 26 : 22);        // these two leave more air around them
        d.setBounds(0, 0, s, s);
        d.setTint(t.getCurrentTextColor());
        android.text.SpannableString x = new android.text.SpannableString("\u25b6 " + label);
        x.setSpan(new android.text.style.ImageSpan(d) {
            @Override public int getSize(android.graphics.Paint p, CharSequence c, int a, int b, android.graphics.Paint.FontMetricsInt f) { return s; }
            @Override public void draw(android.graphics.Canvas c, CharSequence cs, int a, int b, float l, int top, int y, int bottom, android.graphics.Paint p) {
                android.graphics.Paint.FontMetrics m = p.getFontMetrics();
                c.save();
                c.translate(l, y + (m.ascent + m.descent) / 2 - s / 2f);
                getDrawable().draw(c);
                c.restore();
            }
        }, 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return x;
    }

    /** Quiet text button for title bars. */
    static TextView textButton(Context c, String label, View.OnClickListener l) {
        TextView b = text(c, label, 14, SUBTLE, MEDIUM);
        centered(b);
        b.setMinHeight(Math.max(dp(c, 48), touch(c, 44)));
        b.setPadding(dp(c, 12), 0, dp(c, 12), 0);
        tap(b, 10, l);
        return asButton(b);
    }

    /** On/off switch in the current Material shape. */
    static final class Toggle extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private boolean on;

        Toggle(Context c, boolean on) {
            super(c);
            this.on = on;
            setLayoutParams(new LinearLayout.LayoutParams(dp(c, 48), dp(c, 28)));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        boolean on() { return on; }

        void set(boolean b) { on = b; invalidate(); }

        @Override protected void onDraw(android.graphics.Canvas c) {
            float h = getHeight(), r = h / 2, line = Math.max(2, h / 14);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(on ? ACCENT : CARD_HI);
            c.drawRoundRect(0, 0, getWidth(), h, r, r, p);
            if (!on) {
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(line);
                p.setColor(0xFF8A92A3);
                c.drawRoundRect(line / 2, line / 2, getWidth() - line / 2, h - line / 2, r, r, p);
                p.setStyle(android.graphics.Paint.Style.FILL);
            }
            p.setColor(on ? ON_ACCENT : 0xFFB1B8C6);
            c.drawCircle(on ? getWidth() - r : r, r, h * (on ? 0.36f : 0.27f), p);
        }
    }

    /** Focus ring that shows up on amber buttons. */
    static Drawable focusOn(Context c, float radiusDp) { return twoRings(c, 0xFFFFFFFF, radiusDp); }

    /** The amber ring for anything that is filled with a colour of its own. */
    static Drawable focusOver(Context c, float radiusDp) { return twoRings(c, ACCENT, radiusDp); }

    /** A dark line inside the ring keeps it apart from whatever is underneath. */
    private static Drawable twoRings(Context c, int color, float radiusDp) {
        int w = Math.max(3, dp(c, 2.5f)), in = Math.max(2, dp(c, 2));
        GradientDrawable ring = new GradientDrawable(), dark = new GradientDrawable();
        ring.setColor(0);
        ring.setStroke(w, color);
        ring.setCornerRadius(dp(c, radiusDp));
        dark.setColor(0);
        dark.setStroke(in, BG);
        dark.setCornerRadius(Math.max(0, dp(c, radiusDp) - w));
        LayerDrawable both = new LayerDrawable(new Drawable[]{ring, dark});
        both.setLayerInset(1, w, w, w, w);
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused}, both);
        sl.addState(new int[]{}, new ColorDrawable(0));
        return new LayerDrawable(new Drawable[]{sl, new RippleDrawable(new ColorStateList(new int[][]{{android.R.attr.state_pressed}, {android.R.attr.state_focused}, {}},
                new int[]{0x33000000, 0, 0x33000000}), null, round(c, 0xFFFFFFFF, radiusDp))});
    }

    /** The number key that does the same as this row or tab. */
    static TextView keycap(Context c, String key) {
        TextView t = text(c, key, 11, SUBTLE, MEDIUM);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(c, 11));
        centered(t);
        GradientDrawable g = round(c, 0, 4);
        g.setStroke(Math.max(1, dp(c, 1)), 0x59FFFFFF);
        t.setBackground(g);
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 18), dp(c, 18)));
        return t;
    }

    /** Smallest size of something to touch: real dp, which doesn't shrink with the screen. */
    static int touch(Context c, float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics())); }

    /** A hint shown the first few times it could help. */
    static void tip(Activity a, String key, String words, int times) {
        if (undoFor != null && undoFor.isAttachedToWindow()) return;          // a hint can wait, an Undo can't
        if (first(a, key, times)) toast(a, words);
    }

    /** True the first few times it is asked. */
    static boolean first(Activity a, String key, int times) {
        android.content.SharedPreferences p = a.getSharedPreferences("kosherpods_ui", 0);
        int n = p.getInt("tip:" + key, 0);
        if (n >= times) return false;
        p.edit().putInt("tip:" + key, n + 1).apply();
        return true;
    }

    private static final java.util.regex.Pattern HEBREW = java.util.regex.Pattern.compile("[\\u0590-\\u05ff](?:[\\u0590-\\u05ff\\s\\d.,'\"\\u2013-]*[\\u0590-\\u05ff\\d'\"])?");

    /** Hebrew inside an English title keeps its own order, with the numbers that belong to it. */
    static String mixed(String s) {
        int en = -1, he = -1;
        for (int i = 0; i < s.length() && (en < 0 || he < 0); i++) {
            char c = s.charAt(i);
            if (he < 0 && c >= 0x5d0 && c <= 0x5ea) he = i;
            else if (en < 0 && (c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z')) en = i;
        }
        return he < 0 || en < 0 || he < en ? s : HEBREW.matcher(android.os.Build.VERSION.SDK_INT < 29 ? turned(s) : s).replaceAll("$0\u200f");
    }

    static boolean reader(Context c) {
        android.view.accessibility.AccessibilityManager am = (android.view.accessibility.AccessibilityManager) c.getSystemService(Context.ACCESSIBILITY_SERVICE);
        return am != null && am.isTouchExplorationEnabled();
    }

    /** What TalkBack stands on inside this, if anything. */
    static View read(View v) {
        if (v.isAccessibilityFocused()) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View r = read(((ViewGroup) v).getChildAt(i)); if (r != null) return r; }
        return null;
    }

    static void standOn(View v) { if (v != null) v.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null); }

    /** TalkBack goes along with a row that moved to another place in its list, instead of staying with the one now there. */
    static void follow(final android.widget.ListView l, final int pos) {
        if (!reader(l.getContext())) return;
        if (pos < l.getFirstVisiblePosition() || pos > l.getLastVisiblePosition()) l.setSelection(pos);
        l.postDelayed(() -> standOn(l.getChildAt(pos - l.getFirstVisiblePosition())), 120);
    }

    private static final java.util.regex.Pattern NUMBER = java.util.regex.Pattern.compile("(?<=[\\u0590-\\u05ff] )\\d[\\d.,-]*(?<=\\d)(?![\\w])");

    /** Android 9 and older put a number on the wrong side once the title takes two lines: written backwards and marked so, it stays in the line's own order. */
    private static String turned(String s) {
        java.util.regex.Matcher m = NUMBER.matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) m.appendReplacement(b, "\u202e" + new StringBuilder(m.group()).reverse() + "\u202c");
        return m.appendTail(b).toString();
    }

    /** Keeps a very short last word ("14") from standing on a line of its own. */
    static String tied(String s) {
        int i = s.lastIndexOf(' ');
        for (int j = 0; j < s.length(); j++) if (s.charAt(j) >= 0x590 && s.charAt(j) < 0x600) return mixed(s);        // numbers and Hebrew change places around such a space
        return i > 0 && s.length() - i <= 4 ? s.substring(0, i) + "\u00a0" + s.substring(i + 1) : s;
    }

    /** The number key that chooses a chip, small in front of its words. */
    static void keyed(TextView t, int digit) {
        if (!compact(t.getContext()) || !keypad(t.getContext())) return;
        String k = digit + "\u2002";
        android.text.SpannableString x = new android.text.SpannableString(k + t.getText());
        x.setSpan(new android.text.style.RelativeSizeSpan(0.85f), 0, k.length(), 0);
        x.setSpan(new android.text.style.ForegroundColorSpan(SUBTLE), 0, k.length(), 0);
        if (t.getContentDescription() == null) t.setContentDescription(t.getText());
        t.setText(x);
    }

    /** Filter chip: filled when chosen. */
    static TextView chip(Context c, String label, boolean on, View.OnClickListener l) {
        TextView t = text(c, label, 14, TEXT, MEDIUM);
        oneLine(centered(t));
        t.setMinHeight(touch(c, compact(c) ? 44 : 48));      // the pill is drawn a little smaller than what can be touched
        t.setPadding(dp(c, compact(c) ? 12 : 14), 0, dp(c, compact(c) ? 12 : 14), 0);
        t.setMinWidth(touch(c, 44));
        tap(t, 18, l);
        setChip(t, on);
        return asButton(t);
    }

    static void setChip(TextView t, boolean on) {
        Context c = t.getContext();
        int by = tiny(c) ? touch(c, 2) : 0;            // there chips stand so close that the gap must be touchable too
        int in = tiny(c) ? touch(c, 7) : dp(c, compact(c) ? 5 : 6);
        int l = t.getPaddingLeft(), r = t.getPaddingRight();
        t.setBackground(new android.graphics.drawable.InsetDrawable(round(c, on ? TEXT : 0x24FFFFFF, 24), by, in, by, in));
        t.setPadding(l, 0, r, 0);              // an inset background brings padding of its own
        t.setForeground(new android.graphics.drawable.InsetDrawable(on ? focusOver(c, 24) : focus(c, 24), by, in, by, in));
        t.setTextColor(on ? BG : TEXT);
        if (t.getText() instanceof android.text.Spanned) {                         // its number key
            android.text.SpannableString x = new android.text.SpannableString(t.getText());
            for (android.text.style.ForegroundColorSpan k : x.getSpans(0, x.length(), android.text.style.ForegroundColorSpan.class)) {
                int from = x.getSpanStart(k), to = x.getSpanEnd(k);
                x.removeSpan(k);
                x.setSpan(new android.text.style.ForegroundColorSpan(on ? 0xFF4A4F5C : SUBTLE), from, to, 0);
            }
            t.setText(x);
        }
        t.setSelected(on);
    }

    static <T extends View> T asButton(T v) {
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo i) {
                super.onInitializeAccessibilityNodeInfo(host, i);
                i.setClassName("android.widget.Button");
            }
        });
        return v;
    }

    /** Thin rounded progress line. */
    static final class Bar extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private float frac;
        int track = 0x33FFFFFF, fill = ACCENT;

        Bar(Context c) { super(c); }

        void set(float f) { f = Math.max(0, Math.min(1, f)); if (f != frac) { frac = f; invalidate(); } }

        @Override protected void onDraw(android.graphics.Canvas c) {
            float h = getHeight(), r = h / 2;
            p.setColor(track);
            c.drawRoundRect(0, 0, getWidth(), h, r, r, p);
            p.setColor(fill);
            if (frac > 0) c.drawRoundRect(0, 0, Math.max(h, getWidth() * frac), h, r, r, p);
        }
    }

    // ---- layout ----

    static LinearLayout vertical(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout horizontal(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams fill() { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1); }

    static LinearLayout.LayoutParams margins(Context c, LinearLayout.LayoutParams lp, float l, float t, float r, float b) {
        lp.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return lp;
    }

    static ImageView art(Context c, float sizeDp, float radiusDp) {
        ImageView v = new ImageView(c);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        roundCorners(c, v, radiusDp);
        int s = dp(c, sizeDp);
        v.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    /** Icon, headline, explanation and an optional button, centred. For empty and error screens. */
    static LinearLayout message(Context c, int icon, String title, String body, String action, View.OnClickListener l) {
        LinearLayout box = vertical(c);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(c, compact(c) ? 20 : 32), dp(c, compact(c) ? 12 : 48), dp(c, compact(c) ? 20 : 32), dp(c, compact(c) ? 12 : 24));
        box.addView(icon(c, icon, compact(c) ? 30 : 48, SUBTLE));
        TextView t = text(c, title, 18, TEXT, BOLD);
        centered(t);
        box.addView(t, margins(c, matchWrap(), 0, compact(c) ? 8 : 12, 0, 0));
        TextView b = text(c, body, 14, SUBTLE, REGULAR);
        centered(b);
        b.setLineSpacing(0, 1.2f);
        box.addView(b, margins(c, matchWrap(), 0, 6, 0, 0));
        if (action != null) box.addView(primary(c, action, l), margins(c, wrap(), 0, 16, 0, 0));
        return box;
    }

    // ---- feedback ----

    /** Does Android let the app show notifications? */
    static boolean canNotify(Context c) {
        return android.os.Build.VERSION.SDK_INT < 24 || ((android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).areNotificationsEnabled();
    }

    static void allowNotify(Activity a) {
        android.content.Intent i = android.os.Build.VERSION.SDK_INT >= 26
                ? new android.content.Intent("android.settings.APP_NOTIFICATION_SETTINGS").putExtra("android.provider.extra.APP_PACKAGE", a.getPackageName())
                : new android.content.Intent("android.settings.APPLICATION_DETAILS_SETTINGS", android.net.Uri.parse("package:" + a.getPackageName()));
        try { a.startActivity(i); } catch (RuntimeException e) { toast(a, "Allow notifications for Ta Shma in this phone's settings"); }
    }

    static void toast(Context c, String s) {
        if (c instanceof Activity && !((Activity) c).isFinishing()) snack((Activity) c, s, null, null);
        else android.widget.Toast.makeText(c, s, android.widget.Toast.LENGTH_LONG).show();
    }

    private static Runnable undo;
    private static View undoFor;
    static long undoGone;          // when the last one went: an 8 just after it was still meant for it

    /** Key 8 presses the button on the message bar, which the arrow keys can't reach in time. */
    static boolean undo(Activity a) {
        if (undo == null || undoFor == null || undoFor.getContext() != a || !undoFor.isAttachedToWindow()) return false;
        undo.run();
        return true;
    }

    /** The arrow keys moved on: a message must not cover the highlighted row. */
    static void uncover(Activity a) {
        View bar = a.findViewById(android.R.id.content).findViewWithTag("snack"), f = a.getCurrentFocus();
        if (bar == null || f == null || bar.hasFocus()) return;
        android.graphics.Rect x = new android.graphics.Rect(), y = new android.graphics.Rect();
        if (!bar.getGlobalVisibleRect(x) || !f.getGlobalVisibleRect(y) || !android.graphics.Rect.intersects(x, y)) return;
        bar.setVisibility(View.INVISIBLE);                 // 8 still undoes until its time is up
    }

    /** Message bar above the mini player, with an optional action such as Undo. */
    static void snack(final Activity a, String s, String action, final Runnable onAction) {
        final FrameLayout content = a.findViewById(android.R.id.content);
        if (content == null) return;
        View old = content.findViewWithTag("snack");
        if (old != null) content.removeView(old);
        undo = null;
        undoFor = null;
        final LinearLayout bar = horizontal(a);
        bar.setTag("snack");
        final boolean dark = a instanceof PlayerActivity;                // over the artwork, a light bar would outshine everything
        bar.setBackground(round(a, dark ? 0xF7262A34 : 0xFFF1F2F5, 10));
        bar.setPadding(dp(a, 16), dp(a, 4), dp(a, action == null ? 16 : 4), dp(a, 4));
        bar.setMinimumHeight(dp(a, compact(a) ? 40 : 46));
        TextView t = lines(text(a, s, 14, dark ? TEXT : 0xFF14171E, MEDIUM), 3);
        bar.addView(t, weight(1));
        final Runnable hide = () -> { content.removeView(bar); if (action != null) undoGone = android.os.SystemClock.uptimeMillis(); if (undoFor == bar) { undoFor = null; undo = null; } };
        if (action != null) {
            undo = () -> { hide.run(); onAction.run(); };
            undoFor = bar;
            TextView b = text(a, keypad(a) ? action + " (8)" : action, 14, dark ? ACCENT : 0xFF7A4B00, BOLD);
            centered(b);
            b.setMinHeight(touch(a, compact(a) ? 44 : 48));
            b.setPadding(dp(a, 12), 0, dp(a, 12), 0);
            tap(b, 8, v -> { hide.run(); onAction.run(); });
            if (keypad(a)) b.setFocusable(false);             // 8 does it; the highlight would be lost with the bar
            bar.addView(asButton(b));
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        int m = dp(a, 10);
        int below = a instanceof Base ? ((Base) a).bottomBarHeight() : 0;
        lp.setMargins(m, m, m, m + below);
        final boolean over = a instanceof PlayerActivity && compact(a);          // there the buttons are at the bottom: over the artwork instead
        if (over) { lp.gravity = Gravity.TOP; lp.setMargins(m, ((PlayerActivity) a).clock() + dp(a, 6), m, 0); }
        content.addView(bar, lp);
        bar.setAlpha(0f);
        bar.setTranslationY(dp(a, 12));
        bar.animate().alpha(1f).translationY(0).setDuration(160).start();
        if (!over) bar.post(() -> {                           // the row it is about must stay in sight
            int hidden = hidden(a, bar);
            if (hidden <= 0) return;
            for (android.view.ViewParent p = a.getCurrentFocus().getParent(); p instanceof View; p = p.getParent()) {
                if (p instanceof android.widget.ListView) { ((android.widget.ListView) p).scrollListBy(hidden + dp(a, 16)); break; }
                if (p instanceof android.widget.ScrollView) { ((android.widget.ScrollView) p).scrollBy(0, hidden + dp(a, 16)); break; }
            }
            bar.post(() -> {                                  // the last row can't go up any further: then the message does
                if (hidden(a, bar) <= 0 || !bar.isAttachedToWindow()) return;
                lp.gravity = Gravity.TOP;
                lp.topMargin = m + bar.getRootWindowInsets().getSystemWindowInsetTop();
                lp.bottomMargin = 0;
                bar.setLayoutParams(lp);
            });
        });
        bar.announceForAccessibility(action == null ? s : s + ". " + action + (keypad(a) ? ": press 8" : " is at the " + (over ? "top" : "bottom")));
        int stay = action == null ? 2600 : keypad(a) ? 8000 : over ? 4000 : 5000;
        if (android.os.Build.VERSION.SDK_INT >= 29) stay = ((android.view.accessibility.AccessibilityManager) a.getSystemService(Context.ACCESSIBILITY_SERVICE))
                .getRecommendedTimeoutMillis(stay, 4 /* text */ | (action == null ? 0 : 1 /* controls */));
        else if (action != null) {
            if (reader(a)) stay = 20_000;
        }
        bar.postDelayed(hide, stay);
    }

    /** How far the highlighted row reaches under the message bar; 0 without a highlight. */
    private static int hidden(Activity a, View bar) {
        View f = a.getCurrentFocus();
        android.graphics.Rect y = new android.graphics.Rect();
        if (f == null || f.isInTouchMode() || f instanceof EditText || !f.getGlobalVisibleRect(y)) return 0;
        int[] at = new int[2];
        bar.getLocationInWindow(at);
        return y.top > at[1] + bar.getHeight() ? 0 : y.bottom - at[1] + Math.round(bar.getTranslationY());
    }

    // ---- words ----

    static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, sec);
        return String.format(Locale.US, "%d:%02d", m, sec);
    }

    /** "1h 12m", "23 min", "40 sec". */
    static String length(long ms) {
        long m = Math.round(ms / 60000.0);
        if (ms <= 0) return "";
        if (m < 1) return (ms / 1000) + " sec";
        return m < 60 ? m + " min" : (m / 60) + "h" + (m % 60 == 0 ? "" : " " + (m % 60) + "m");
    }

    /** "Today", "Yesterday", "Tue", "Dec 5", "Dec 5, 2023". */
    static String day(Context c, long t) {
        if (t <= 0) return "";
        long now = System.currentTimeMillis();
        if (DateUtils.isToday(t) || t > now) return "Today";
        if (DateUtils.isToday(t + DateUtils.DAY_IN_MILLIS)) return "Yesterday";
        java.util.Calendar a = java.util.Calendar.getInstance(), b = java.util.Calendar.getInstance();
        b.setTimeInMillis(t);
        if (now - t < 6 * DateUtils.DAY_IN_MILLIS) return new java.text.SimpleDateFormat("EEEE", Locale.US).format(b.getTime());
        return new java.text.SimpleDateFormat(a.get(java.util.Calendar.YEAR) == b.get(java.util.Calendar.YEAR) ? "MMM d" : "MMM d, yyyy", Locale.US).format(b.getTime());
    }

    static String count(int n, String one) { return String.format(Locale.US, "%,d %s%s", n, one, n == 1 ? "" : "s"); }

    static int mix(int a, int b, float t) {
        return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    // ---- questions ----

    static void confirm(Activity a, String title, String msg, String yes, final Runnable onYes) {
        new Sheet(a).title(title).message(msg).action(yes, onYes).show();
    }

    interface Text { void got(String s); }

    /** One line of text: a name for a playlist. */
    static void ask(final Activity a, String title, String hint, String now, String yes, final Text then) {
        final EditText in = field(a, hint);
        in.setText(now);
        in.setSelection(now.length());
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        final Runnable ok = () -> { String s = in.getText().toString().trim(); if (!s.isEmpty()) then.got(s); };
        final Sheet s = new Sheet(a).title(title).view(in).action(yes, ok).focus(in).show();
        in.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        in.setOnEditorActionListener((v, id, e) -> { s.dismiss(); ok.run(); return true; });
    }

    /** Runs the action now if no PIN is set, otherwise only after the correct PIN is entered. */
    static void withPin(final Activity a, final Runnable action) {
        final Store store = new Store(a);
        if (!store.hasPin()) { action.run(); return; }
        final EditText in = field(a, "PIN");
        in.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        final Runnable ok = () -> {
            int wait = store.pinWait();
            if (wait > 0) toast(a, "Too many wrong tries. Wait " + (wait < 90 ? wait + " seconds" : (wait + 59) / 60 + " minutes"));
            else if (store.checkPin(in.getText().toString())) action.run();
            else toast(a, "Wrong PIN");
        };
        final Sheet s = new Sheet(a).title("Enter PIN").message("Changing the allowed list needs the PIN.").view(in).action("OK", ok).show();
        in.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        in.setOnEditorActionListener((v, id, e) -> { s.dismiss(); ok.run(); return true; });
        in.requestFocus();
    }
}
