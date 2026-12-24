package app.kosherpods;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;

/** Drawn cover for shows that have no artwork (or whose artwork won't load): a colour wash with the show's name. */
final class Cover extends Drawable {
    private final String name;
    private final int color;
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private StaticLayout text;

    Cover(Context c, String name) {
        this.name = name == null || name.trim().isEmpty() ? "Ta Shma" : name.trim();
        color = Tint.fromName(this.name);
        tp.setTypeface(Ui.font(c, Ui.BOLD));
        tp.setColor(0xFFFFFFFF);
    }

    int color() { return color; }

    @SuppressWarnings("deprecation")
    @Override protected void onBoundsChange(Rect b) {
        if (b.width() <= 0) return;
        bg.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, Ui.mix(color, 0xFFFFFFFF, 0.14f), Ui.mix(color, 0xFF000000, 0.45f), Shader.TileMode.CLAMP));
        int w = b.width() - 2 * pad(b);
        String shown = b.width() < 1 ? "" : name;
        float size = b.width() / 6.2f;
        do {
            tp.setTextSize(size);
            text = new StaticLayout(shown, tp, w, Layout.Alignment.ALIGN_NORMAL, 1f, 0, false);
            size *= 0.92f;
        } while (size > b.width() / 11f && (text.getLineCount() > 4 || breaksWord(w)));
        if (text.getLineCount() > 5) {
            String cut = shown.substring(0, Math.max(1, text.getLineEnd(4) - 1)).trim();
            text = new StaticLayout(cut + "\u2026", tp, w, Layout.Alignment.ALIGN_NORMAL, 1f, 0, false);
        }
    }

    private boolean breaksWord(int w) {
        for (String s : TextUtils.split(name, "\\s+")) if (tp.measureText(s) > w) return true;
        return false;
    }

    private int pad(Rect b) { return Math.round(b.width() * 0.1f); }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        c.drawRect(b, bg);
        if (text == null) return;
        c.save();
        c.translate(b.left + pad(b), b.bottom - pad(b) - text.getHeight());
        text.draw(c);
        c.restore();
    }

    @Override public void setAlpha(int a) { }

    @Override public void setColorFilter(ColorFilter f) { }

    @SuppressWarnings("deprecation")
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
