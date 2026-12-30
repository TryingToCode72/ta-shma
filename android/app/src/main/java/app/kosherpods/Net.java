package app.kosherpods;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tiny HTTP + background-work helpers. */
final class Net {
    static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final int MAX_BYTES = 40 * 1024 * 1024;

    static byte[] get(String url) throws IOException { return get(url, null); }

    /**
     * marks holds {ETag, Last-Modified} from last time (or nulls) and is updated from the reply.
     * Returns null when the server says nothing changed.
     */
    static byte[] get(String url, String[] marks) throws IOException {
        String current = url;
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "TaShma/1.0 (Android podcast player)");
            if (marks != null && marks[0] != null) c.setRequestProperty("If-None-Match", marks[0]);
            if (marks != null && marks[1] != null) c.setRequestProperty("If-Modified-Since", marks[1]);
            int code = c.getResponseCode();
            if (code == 304 && marks != null) { c.disconnect(); return null; }
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new IOException("Redirect without location");
                current = new URL(new URL(current), loc).toString();
                continue;
            }
            if (code != 200) {
                c.disconnect();
                throw new IOException("HTTP " + code);
            }
            if (marks != null) { marks[0] = c.getHeaderField("ETag"); marks[1] = c.getHeaderField("Last-Modified"); }
            try (InputStream in = c.getInputStream()) {
                return readAll(in);
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > MAX_BYTES) throw new IOException("Too large");      // an audio stream, not a feed
        }
        return out.toByteArray();
    }

    static String sha(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    static File cacheFile(Context c, String dir, String key) {
        File d = new File(c.getCacheDir(), dir);
        d.mkdirs();
        return new File(d, sha(key));
    }

    /** Writes a copy first and swaps it in, so a full disk or a kill can't leave half a file. */
    static boolean writeFile(File f, byte[] data) {
        File tmp = new File(f.getPath() + "." + Thread.currentThread().getId() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(data);
            o.getFD().sync();
        } catch (IOException e) {
            tmp.delete();
            return false;
        }
        if (tmp.renameTo(f)) return true;
        tmp.delete();
        return false;
    }

    static byte[] readFile(File f) {
        if (!f.exists()) return null;
        try (FileInputStream in = new FileInputStream(f)) {
            return readAll(in);
        } catch (IOException e) {
            return null;
        }
    }

    interface Callback<T> {
        void done(T result, Exception error);
    }

    interface Job<T> {
        T run() throws Exception;
    }

    static <T> void async(final Job<T> job, final Callback<T> cb) {
        POOL.execute(new Runnable() {
            @Override public void run() {
                T r = null;
                Exception err = null;
                try {
                    r = job.run();
                } catch (Exception e) {
                    err = e;
                } catch (Throwable e) {              // out of memory on a huge feed
                    err = new Exception(e);
                }
                final T fr = r;
                final Exception fe = err;
                MAIN.post(new Runnable() {
                    @Override public void run() { cb.done(fr, fe); }
                });
            }
        });
    }
}
