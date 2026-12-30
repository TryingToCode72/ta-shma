package app.kosherpods;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Debug builds only. Drives the screenshot tour in ui-grading/capture.sh:
 *   --es cmd seed                 sync the real list, follow a few shows, queue episodes, leave progress
 *   --es cmd play [--ei n 0]      play the n-th episode of the first demo show
 *   --es cmd open --es screen X   open an activity by class name, optionally --es show "title part"
 */
public class DemoActivity extends Activity {
    static final String[] FOLLOW = {"Meaningful People", "Halacha Headlines", "18Forty", "Jewish History Soundbites",
            "TYH Nation Podcast", "The Shmuz", "Unorthodox Celebrity", "Living L", "Behind the Bima", "Daf Yomi with Rabbi"};

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final Intent in = getIntent();
        final String cmd = in.getStringExtra("cmd");
        Net.async(new Net.Job<Intent>() {
            @Override public Intent run() throws Exception {
                if ("seed".equals(cmd)) { seed(); return null; }
                if ("play".equals(cmd)) return null;
                Intent out = new Intent().setClassName(DemoActivity.this, "app.kosherpods." + in.getStringExtra("screen"));
                String t = in.getStringExtra("show");
                if (t != null) { Show s = byTitle(t); if (s != null) out.putExtra("feed", s.feedUrl); }
                String ex = in.getStringExtra("extra");
                if (ex != null) for (String kv : ex.split(";")) { int q = kv.indexOf('='); String v = kv.substring(q + 1); if (v.equals("true")) out.putExtra(kv.substring(0, q), true); else out.putExtra(kv.substring(0, q), v); }
                return out;
            }
        }, new Net.Callback<Intent>() {
            @Override public void done(Intent r, Exception e) {
                if (e != null) Log.e("TaShmaDemo", "failed " + cmd, e);
                if ("play".equals(cmd)) { play(in.getIntExtra("n", 0)); return; }
                if (r != null) startActivity(r);
                Log.i("TaShmaDemo", "done " + cmd);
                finish();
            }
        });
    }

    private Show byTitle(String t) {
        for (Show s : new Store(this).shows()) if (s.title.toLowerCase(java.util.Locale.ROOT).contains(t.toLowerCase(java.util.Locale.ROOT))) return s;
        return null;
    }

    private void seed() throws Exception {
        // the Atom has no keys, though the tour presses some
        if (getResources().getDisplayMetrics().widthPixels <= 280) getSharedPreferences("kosherpods_ui", 0).edit().putBoolean("touch", true).commit();
        // the screenshot build carries the list this branch would publish
        try (java.io.InputStream in = getAssets().open("allowlist.json")) { new Store(this).setRemote(Net.readAll(in), null, ""); }
        catch (java.io.IOException e) { Sync.run(this); }
        Store store = new Store(this);
        Library lib = new Library(this);
        List<Episode> q = new ArrayList<>();
        int k = 0;
        for (String t : FOLLOW) {
            Show s = byTitle(t);
            if (s == null) { Log.w("TaShmaDemo", "no show " + t); continue; }
            store.setMine(s.feedUrl, true);
            try {
                FeedParser.Feed f = FeedParser.load(this, s.feedUrl);
                if (f.episodes.isEmpty()) continue;
                Episode e = f.episodes.get(Math.min(k % 3, f.episodes.size() - 1)).withShow(s);
                if (k > 0 && q.size() < 5) q.add(e);
                if (f.episodes.size() > 3) {
                    long d = f.episodes.get(1).withShow(s).durationMs();
                    store.setPosition(f.episodes.get(1).audioUrl, (int) (Math.max(600000, d) * (0.2 + 0.1 * (k % 6))));
                    store.setPlayed(f.episodes.get(3).audioUrl, true);
                    lib.addHistory(f.episodes.get(3).withShow(s));
                    if (k < 6) lib.addHistory(f.episodes.get(1));
                    if (k == 6) lib.setNextUp(s.feedUrl, f.episodes.get(2).withShow(s));
                    if (k % 2 == 0) lib.setSaved(f.episodes.get(2).withShow(s), true);
                    if (k == 1 || k == 3) { lib.setWifiOnly(false); Downloads.start(this, f.episodes.get(k == 1 ? 1 : 0).withShow(s)); }
                }
                k++;
            } catch (Exception e) {
                Log.w("TaShmaDemo", "feed failed " + t + ": " + e);
            }
        }
        lib.setQueue(q);
        for (String[] pl : lib.playlists()) lib.deletePlaylist(pl[0]);
        String shabbos = lib.newPlaylist("Erev Shabbos"), drive = lib.newPlaylist("Long drives");
        for (int i = 0; i < q.size(); i++) { if (i < 5) lib.addToPlaylist(shabbos, q.get(i)); if (i % 2 == 0) lib.addToPlaylist(drive, q.get(i)); }
        Feeds.check(this);
        android.content.SharedPreferences.Editor p = getSharedPreferences("kosherpods_library", MODE_PRIVATE).edit();
        int[] minutes = {42, 75, 18, 0, 96, 55, 31};
        for (int i = 0; i < 7; i++) p.putInt("listen:" + new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                .format(new java.util.Date(System.currentTimeMillis() - (6 - i) * 86400000L)), minutes[i] * 60);
        int heard = 9200;
        for (Show s : new Store(this).myShows()) if (heard > 900) { lib.addListening(0, s.feedUrl); getSharedPreferences("kosherpods_stats", MODE_PRIVATE).edit().putInt("show:" + new java.text.SimpleDateFormat("yyyyMM", java.util.Locale.US).format(new java.util.Date()) + ":" + s.key(), heard).commit(); heard = heard * 2 / 3; }
        p.commit();
        if (Ui.compact(this) && getResources().getDisplayMetrics().widthPixels > 280) getSharedPreferences("kosherpods_ui", MODE_PRIVATE).edit().putBoolean("keypad", true).commit();       // as after the first key press on an F21
    }

    private void play(final int n) {
        final Show s = byTitle(FOLLOW[0]);
        Net.async(new Net.Job<Episode>() {
            @Override public Episode run() throws Exception { return FeedParser.load(DemoActivity.this, s.feedUrl).episodes.get(n).withShow(s); }
        }, new Net.Callback<Episode>() {
            @Override public void done(Episode ep, Exception e) {
                if (ep != null) {
                    long d = ep.durationMs();
                    if (d > 0) new Store(DemoActivity.this).setPosition(ep.audioUrl, (int) (d * 0.37));
                    PlayerService.play(DemoActivity.this, s, ep);
                    startActivity(new Intent(DemoActivity.this, PlayerActivity.class));
                }
                Log.i("TaShmaDemo", "done play");
                finish();
            }
        });
    }
}
