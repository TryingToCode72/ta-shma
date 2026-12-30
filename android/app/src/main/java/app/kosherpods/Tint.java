package app.kosherpods;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;

import java.util.HashMap;
import java.util.Map;

/** Picks a background colour out of artwork, dark enough for white text. */
final class Tint {
    private static final Map<String, Integer> CACHE = new HashMap<>();

    static int of(String key, Bitmap b) {
        Integer hit = CACHE.get(key);
        if (hit != null) return hit;
        int c = pick(b);
        CACHE.put(key, c);
        return c;
    }

    /** Between slate and brown. */
    private static final int QUIET = 0xFF5A4B44;

    private static int pick(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 24, 24, true);
        int[] px = new int[24 * 24];
        s.getPixels(px, 0, 24, 0, 0, 24, 24);
        float[] weight = new float[12], hueX = new float[12], hueY = new float[12], sat = new float[12], val = new float[12];
        int[] many = new int[12];
        float[] hsv = new float[3];
        for (int p : px) {
            Color.colorToHSV(p, hsv);
            float w = hsv[1] * hsv[1] * (0.25f + hsv[2]);     // colourful and bright pixels count most
            if (hsv[1] < 0.15f || hsv[2] < 0.12f) continue;
            int bin = Math.min(11, (int) (hsv[0] / 30f));
            weight[bin] += w;
            many[bin]++;
            hueX[bin] += w * (float) Math.cos(Math.toRadians(hsv[0]));
            hueY[bin] += w * (float) Math.sin(Math.toRadians(hsv[0]));
            sat[bin] += w * hsv[1];
            val[bin] += w * hsv[2];
        }
        int best = 0;
        for (int i = 1; i < 12; i++) if (weight[i] > weight[best]) best = i;
        if (weight[best] < 6f) return 0xFF3A4152;             // black-and-white art: neutral slate
        if (muddy(hueX[best], hueY[best])) {                  // skin, wood, orange and yellow go brown when dark: prefer another strong colour in the art
            int second = -1;
            for (int i = 0; i < 12; i++) if (!muddy(hueX[i], hueY[i]) && many[i] >= 58 && weight[i] > weight[best] * 0.2f && weight[i] > 6f && (second < 0 || weight[i] > weight[second])) second = i;
            if (second >= 0) best = second;
            else if (many[best] < 144) return QUIET;               // a face or a banner: a hint of its warmth, no more
        }
        float h = (float) Math.toDegrees(Math.atan2(hueY[best], hueX[best]));
        return safe(h < 0 ? h + 360 : h, sat[best] / weight[best]);
    }

    private static boolean muddy(float x, float y) {
        double h = Math.toDegrees(Math.atan2(y, x));
        return h >= 14 && h < 75;
    }

    /** Same hue, brought to a brightness where white text has at least 5.5:1 contrast. */
    private static int safe(float hue, float sat) {
        // dark yellow turns olive: lean towards a quiet bronze
        if (hue > 38 && hue < 75) { hue = 36; sat = Math.min(sat, 0.5f); }
        else if (hue >= 14 && hue <= 38) sat = Math.min(sat, 0.5f);           // a quiet brown
        else if (hue >= 75 && hue < 100) { hue = 105; sat = Math.min(sat, 0.5f); }
        float v = 0.62f;
        int c = Color.HSVToColor(new float[]{hue, Math.min(0.78f, Math.max(0.35f, sat)), v});
        while (luminance(c) > 0.14f && v > 0.2f) {
            v -= 0.03f;
            c = Color.HSVToColor(new float[]{hue, Math.min(0.78f, Math.max(0.35f, sat)), v});
        }
        return c;
    }

    static double luminance(int c) { return 0.2126 * lin(Color.red(c)) + 0.7152 * lin(Color.green(c)) + 0.0722 * lin(Color.blue(c)); }

    private static double lin(int v) { double x = v / 255.0; return x <= 0.03928 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4); }

    /** Top-to-bottom wash from the artwork colour into the app background. */
    static GradientDrawable wash(int color, float strength) {
        int top = Ui.mix(Ui.BG, color, strength);
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{top, Ui.mix(Ui.BG, color, strength * 0.55f), Ui.BG});
    }

    /** The same, but only behind the top of a page: rows further down stay on the plain background. */
    static android.graphics.drawable.Drawable header(int color, float strength, int height) {
        android.graphics.drawable.LayerDrawable d = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                new android.graphics.drawable.ColorDrawable(Ui.BG), wash(color, strength)});
        d.setLayerHeight(1, height);
        d.setLayerGravity(1, android.view.Gravity.TOP | android.view.Gravity.FILL_HORIZONTAL);
        return d;
    }

    /** Steady colour for shows without artwork. */
    static int fromName(String name) {
        int h = 0;
        for (int i = 0; i < name.length(); i++) h = h * 31 + name.charAt(i);
        return safe(Math.abs(h % 360), 0.6f);
    }
}
