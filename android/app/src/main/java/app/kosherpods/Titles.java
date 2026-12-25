package app.kosherpods;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The newest episodes of every allowed show, from one small file that the GitHub job makes (scripts/titles.py).
 * EpisodeIndex knows more about the shows that were opened; this covers all the others.
 */
final class Titles {
    private static final long EVERY_MS = 2L * 24 * 60 * 60 * 1000;
    private static final java.util.concurrent.atomic.AtomicBoolean busy = new java.util.concurrent.atomic.AtomicBoolean();

    /** The download with each title made ready for searching in front, so that a search needn't do it 30,000 times. */
    private static File file(Context c) { return new File(c.getFilesDir(), "titles.gz"); }

    static boolean has(Context c) { return file(c).exists(); }

    private static SharedPreferences marks(Context c) { return c.getApplicationContext().getSharedPreferences("kosherpods_http", Context.MODE_PRIVATE); }

    /** In the background, on Wi-Fi, when the copy here is a few days old. */
    static void refresh(Context c) { refresh(c, () -> { }); }

    /** then: on the main thread, when there was something new. */
    static void refresh(Context c, final Runnable then) {
        final Context app = c.getApplicationContext();
        long gone = System.currentTimeMillis() - marks(app).getLong("titles_at", 0);
        boolean old = gone < 0 || gone > 7 * EVERY_MS || !has(app);           // someone who is never on Wi-Fi gets it now and then: it is under 2 MB
        if (gone >= 0 && gone < EVERY_MS && has(app) || !Downloads.online(app) || !Downloads.onWifi(app) && !(old && Downloads.canStream(app)) || !busy.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            int was = EpisodeIndex.version;
            try { load(app); if (EpisodeIndex.version != was) Net.MAIN.post(then); } catch (Throwable ignored) { } finally { busy.set(false); }
        }, "titles");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** Blocking, for someone who asked to look further. */
    static void now(Context c) {
        if (has(c) || !busy.compareAndSet(false, true)) return;
        try { load(c.getApplicationContext()); } catch (Exception ignored) { } finally { busy.set(false); }
    }

    static long written(Context c) { return file(c).lastModified(); }

    private static void load(Context c) throws IOException {
        SharedPreferences p = marks(c);
        String[] m = has(c) ? new String[]{p.getString("titles_e", null), null} : new String[2];
        byte[] data = Net.get(Config.TITLES_URL, m);
        if (data != null && !store(new ByteArrayInputStream(data), file(c))) return;
        p.edit().putLong("titles_at", System.currentTimeMillis()).putString("titles_e", m[0]).apply();
        if (data != null) EpisodeIndex.version++;
    }

    /** False when it isn't the file it should be. */
    static boolean store(InputStream from, File to) throws IOException {
        File tmp = new File(to.getPath() + ".tmp");
        int n = 0;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new GZIPInputStream(from), StandardCharsets.UTF_8), 1 << 16);
             Writer out = new OutputStreamWriter(new GZIPOutputStream(new FileOutputStream(tmp), 1 << 15), StandardCharsets.UTF_8)) {
            String line = in.readLine();
            if (line == null || !line.startsWith("tashma-titles\t1\t")) return false;
            while ((line = in.readLine()) != null) {
                if (line.startsWith("S\t")) { out.write(line); out.write('\n'); continue; }
                String[] w = line.split("\t");
                if (w.length != 4) continue;
                out.write(Search.fold(w[2]));
                out.write('\t');
                out.write(line);
                out.write('\n');
                n++;
            }
        } catch (IOException e) {
            tmp.delete();
            throw e;
        }
        if (n > 0 && tmp.renameTo(to)) return true;
        tmp.delete();
        return false;
    }

    interface Test { boolean ok(String folded); }

    interface In { boolean ok(Show s, String folded); }

    interface Found { void add(Episode e); }

    /** Blocking. Gives every episode whose title passes, in shows that are allowed and not in skip, at most per a show. */
    static void each(Context c, Store store, Set<String> skip, Test test, int per, Found to) { each(c, store, skip, (s, t) -> test.ok(t), per, to); }

    static void each(Context c, Store store, Set<String> skip, In test, int per, Found to) {
        if (!has(c)) return;
        Map<String, Show> shows = new HashMap<>();
        for (Show s : store.shows()) if (!skip.contains(s.key())) shows.put(s.key(), s);
        each(file(c), shows, test, per, to);
    }

    static void each(File f, Map<String, Show> shows, In test, int per, Found to) {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new GZIPInputStream(new FileInputStream(f), 1 << 15), StandardCharsets.UTF_8), 1 << 16)) {
            Show s = null;
            int n = 0;
            for (String line; (line = in.readLine()) != null; ) {
                if (line.startsWith("S\t")) { s = shows.get(line.substring(2)); n = 0; continue; }
                if (s == null || n >= per) continue;
                int tab = line.indexOf('\t');
                String folded = tab < 0 ? "" : line.substring(0, tab);
                if (folded.isEmpty() || !test.ok(s, folded)) continue;
                String[] w = line.split("\t");
                if (w.length != 5) continue;
                Episode e = new Episode();
                e.title = w[3];
                e.audioUrl = w[4];
                try { e.pubMillis = Long.parseLong(w[1]) * 60_000L; } catch (NumberFormatException x) { continue; }          // one bad line
                e.duration = w[2].equals("0") ? "" : FeedParser.formatDuration(w[2].trim());
                e.cut = true;                                  // Notes.full() finds the rest
                e.folded(folded);
                to.add(e.withShow(s));
                n++;
            }
        } catch (IOException | RuntimeException ignored) {          // what was found so far will do
        }
    }
}
