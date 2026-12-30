package app.kosherpods;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Loads podcast artwork with memory + disk caching. Falls back to a drawn cover. */
final class ImageLoader {
    private static final int DISK_PX = 640;
    /** Own threads, so slow feeds never hold up artwork. */
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> MEM = new LruCache<String, Bitmap>((int) Math.min(32L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 6)) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    interface Done { void color(int color, Bitmap b); }

    static void load(Context c, String url, String name, ImageView into, int sizePx) { load(c, url, name, into, sizePx, null); }

    /** done gets the artwork's colour (and the bitmap, or null when a drawn cover is shown). */
    static void load(final Context c, final String url, final String name, final ImageView into, final int sizePx, final Done done) {
        final String key = (url == null || url.isEmpty() ? "cover:" + name : url) + "@" + bucket(sizePx);
        if (key.equals(into.getTag()) && into.getDrawable() != null && done == null) return;
        into.setTag(key);
        if (url == null || url.isEmpty()) { cover(c, name, into, done); return; }
        Bitmap hit = MEM.get(key);
        if (hit != null) {
            into.setImageBitmap(hit);
            if (done != null) done.color(Tint.of(url, hit), hit);
            return;
        }
        into.setImageDrawable(new android.graphics.drawable.ColorDrawable(Ui.CARD_HI));
        final Context app = c.getApplicationContext();
        POOL.execute(() -> {
            if (!key.equals(into.getTag())) return;            // scrolled past before its turn
            Bitmap b = null;
            try { b = fetch(app, url, bucket(sizePx)); } catch (Throwable ignored) { }
            final Bitmap r = b;
            Net.MAIN.post(() -> {
                if (r != null) MEM.put(key, r);
                if (!key.equals(into.getTag())) return;
                if (r == null) { cover(c, name, into, done); return; }
                into.setImageBitmap(r);
                into.setAlpha(0f);
                into.animate().alpha(1f).setDuration(140).start();
                if (done != null) done.color(Tint.of(url, r), r);
            });
        });
    }

    private static void cover(Context c, String name, ImageView into, Done done) {
        Cover v = new Cover(c, name);
        into.setImageDrawable(v);
        if (done != null) done.color(v.color(), null);
    }

    private static int bucket(int px) { return px <= 120 ? 120 : px <= 240 ? 240 : px <= 420 ? 420 : 720; }

    /** Blocking. */
    static Bitmap fetch(Context app, String url, int sizePx) throws Exception {
        File f = Net.cacheFile(app, "img", url);
        byte[] data = Net.readFile(f);
        if (data == null) {
            data = Net.get(url);
            // Some feeds carry 3000-pixel covers. Keep a phone-sized copy.
            Bitmap big = decode(data, DISK_PX);
            if (big != null && data.length > 200_000) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                big.compress(Bitmap.CompressFormat.JPEG, 88, o);
                data = o.toByteArray();
            }
            if (big != null) Net.writeFile(f, data);
        }
        return decode(data, sizePx);
    }

    private static Bitmap decode(byte[] data, int sizePx) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        int sample = 1;
        while (o.outWidth / (sample * 2) >= sizePx && o.outHeight / (sample * 2) >= sizePx) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        o2.inPreferredConfig = Bitmap.Config.RGB_565;   // half the memory; artwork has no transparency
        return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
    }
}
