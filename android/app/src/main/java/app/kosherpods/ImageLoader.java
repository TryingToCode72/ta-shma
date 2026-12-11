package app.kosherpods;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;

/** Loads podcast artwork with memory + disk caching. */
final class ImageLoader {
    private static final LruCache<String, Bitmap> MEM = new LruCache<String, Bitmap>((int) Math.min(24L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 8)) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    static void load(final Context c, final String url, final ImageView into, final int sizePx) {
        into.setTag(url);
        if (url == null || url.isEmpty()) {
            into.setImageResource(R.mipmap.ic_launcher);
            return;
        }
        final String key = url + "@" + sizePx;
        Bitmap hit = MEM.get(key);
        if (hit != null) { into.setImageBitmap(hit); return; }
        into.setImageDrawable(null);
        into.setBackgroundColor(0x11000000);
        final Context app = c.getApplicationContext();
        Net.async(new Net.Job<Bitmap>() {
            @Override public Bitmap run() throws Exception {
                File f = Net.cacheFile(app, "img", url);
                byte[] data = Net.readFile(f);
                if (data == null) {
                    data = Net.get(url);
                    Net.writeFile(f, data);
                }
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
        }, new Net.Callback<Bitmap>() {
            @Override public void done(Bitmap b, Exception e) {
                if (b != null) MEM.put(key, b);
                if (!url.equals(into.getTag())) return;
                into.setBackgroundColor(0);
                if (b != null) into.setImageBitmap(b);
                else into.setImageResource(R.mipmap.ic_launcher);
            }
        });
    }
}
