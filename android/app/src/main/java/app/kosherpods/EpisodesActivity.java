package app.kosherpods;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Episode list for one allowlisted show. */
public class EpisodesActivity extends Activity implements PlayerService.Listener {
    private Store store;
    private Show show;
    private final List<Episode> episodes = new ArrayList<>();
    private BaseAdapter adapter;
    private TextView status;
    private ProgressBar spinner;
    private MiniPlayer mini;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        lib = new Library(this);
        show = store.find(getIntent().getStringExtra("feed"));
        if (show == null) { // not on the allowlist: refuse
            Ui.toast(this, "That show is not on your allowed list.");
            finish();
            return;
        }
        setTitle("");
        getActionBar().setDisplayHomeAsUpEnabled(true);

        LinearLayout root = Ui.vertical(this, 0);
        spinner = new ProgressBar(this);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        sp.gravity = Gravity.CENTER_HORIZONTAL;
        sp.topMargin = Ui.dp(this, 24);
        root.addView(spinner, sp);
        status = Ui.text(this, "", 14, Ui.SUBTLE, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        status.setVisibility(View.GONE);
        root.addView(status, Ui.matchWrap());
        ListView list = new ListView(this);
        Ui.styleList(this, list);
        list.setPadding(0, 0, 0, Ui.dp(this, 12));
        list.addHeaderView(header(), null, false);
        root.addView(list, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        mini = new MiniPlayer(this);
        root.addView(mini.view, Ui.matchWrap());
        setContentView(root);

        adapter = new BaseAdapter() {
            @Override public int getCount() { return episodes.size(); }
            @Override public Object getItem(int i) { return episodes.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convert, ViewGroup parent) { return row(convert, episodes.get(i)); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
                pos -= 1; // header
                if (pos < 0) return;
                PlayerService.play(EpisodesActivity.this, show, episodes.get(pos));
                startActivity(new Intent(EpisodesActivity.this, PlayerActivity.class));
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> a, View v, int pos, long id) {
                if (pos < 1) return false;
                episodeMenu(episodes.get(pos - 1));
                return true;
            }
        });
        load();
    }

    private Library lib;
    private final List<Episode> allEpisodes = new ArrayList<>();

    private void episodeMenu(final Episode e) {
        e.withShow(show);
        final boolean done = store.played(e.audioUrl);
        final int dl = Downloads.state(this, e.audioUrl);
        final boolean queued = lib.inQueue(e.audioUrl);
        final String[] opts = {
                "Play next",
                queued ? "Remove from Up Next" : "Add to end of Up Next",
                dl == Downloads.NONE || dl == Downloads.FAILED ? "Download" : "Delete download",
                done ? "Mark unplayed" : "Mark played",
                "Show notes"};
        new AlertDialog.Builder(this).setTitle(e.title).setItems(opts, new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface d, int w) {
                switch (w) {
                    case 0: lib.enqueue(e, true); Ui.toast(EpisodesActivity.this, "Playing next"); break;
                    case 1: if (queued) lib.dequeue(e.audioUrl); else { lib.enqueue(e, false); Ui.toast(EpisodesActivity.this, "Added to Up Next"); } break;
                    case 2:
                        if (dl == Downloads.NONE || dl == Downloads.FAILED) {
                            if (Downloads.start(EpisodesActivity.this, e))
                                Ui.toast(EpisodesActivity.this, lib.wifiOnly() && !Downloads.onWifi(EpisodesActivity.this) ? "Will download on Wi-Fi" : "Downloading");
                            else Ui.toast(EpisodesActivity.this, "Couldn't start the download");
                        } else Downloads.delete(EpisodesActivity.this, e.audioUrl);
                        break;
                    case 3: store.setPlayed(e.audioUrl, !done); applyFilter(); break;
                    default:
                        new AlertDialog.Builder(EpisodesActivity.this).setTitle(e.title)
                                .setMessage(FeedParser.plain(e.description)).setPositiveButton("Close", null).show();
                }
                adapter.notifyDataSetChanged();
            }
        }).show();
    }

    private void applyFilter() {
        episodes.clear();
        boolean hide = lib.hidePlayed();
        for (Episode e : allEpisodes) if (!hide || !store.played(e.audioUrl)) episodes.add(e);
        adapter.notifyDataSetChanged();
    }

    private void showSettings() {
        final String f = show.feedUrl;
        String[] opts = {
                "Playback speed: " + (lib.showSpeed(f) > 0 ? Pickers.speed(lib.showSpeed(f)) : "default (" + Pickers.speed(lib.defaultSpeed()) + ")"),
                "Skip intro: " + (lib.introSec(f) == 0 ? "off" : lib.introSec(f) + " s"),
                "Skip outro: " + (lib.outroSec(f) == 0 ? "off" : lib.outroSec(f) + " s"),
                "Auto-download new episodes: " + (lib.autoDownload(f) ? "on" : "off")};
        final int[] secs = {0, 5, 10, 15, 20, 30, 45, 60, 90, 120, 180};
        new AlertDialog.Builder(this).setTitle("Show settings").setItems(opts, new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface d, int w) {
                if (w == 0) Pickers.speed(EpisodesActivity.this, "Speed for this show", lib.showSpeed(f), "Use default", new Pickers.FloatPick() {
                    @Override public void pick(float v) { lib.setShowSpeed(f, v); showSettings(); }
                });
                else if (w == 1) Pickers.seconds(EpisodesActivity.this, "Skip the first…", lib.introSec(f), secs, new Pickers.IntPick() {
                    @Override public void pick(int v) { lib.setIntroSec(f, v); showSettings(); }
                });
                else if (w == 2) Pickers.seconds(EpisodesActivity.this, "Skip the last…", lib.outroSec(f), secs, new Pickers.IntPick() {
                    @Override public void pick(int v) { lib.setOutroSec(f, v); showSettings(); }
                });
                else {
                    boolean on = !lib.autoDownload(f);
                    lib.setAutoDownload(f, on);
                    if (on) { store.setMine(f, true); autoDownloadNewest(); invalidateOptionsMenu(); }
                    showSettings();
                }
            }
        }).setNegativeButton("Done", null).show();
    }

    /** Auto-download: fetch the newest unplayed episode if it isn't downloaded yet. */
    private void autoDownloadNewest() {
        if (!lib.autoDownload(show.feedUrl) || allEpisodes.isEmpty()) return;
        Episode newest = allEpisodes.get(0);
        if (!store.played(newest.audioUrl) && Downloads.state(this, newest.audioUrl) == Downloads.NONE) {
            Downloads.start(this, newest.withShow(show));
        }
    }

    private ImageView headArt;
    private TextView headTitle, headSub, headCount;

    private View header() {
        LinearLayout box = Ui.vertical(this, 0);
        box.setPadding(Ui.dp(this, 18), Ui.dp(this, 4), Ui.dp(this, 18), Ui.dp(this, 12));
        LinearLayout row = Ui.horizontal(this);
        headArt = new ImageView(this);
        headArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.roundCorners(this, headArt, 18);
        int size = Ui.dp(this, 112);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.rightMargin = Ui.dp(this, 16);
        row.addView(headArt, lp);
        LinearLayout texts = Ui.vertical(this, 0);
        headTitle = Ui.text(this, show.title, 22, Ui.TEXT, true);
        headTitle.setMaxLines(3);
        headTitle.setEllipsize(TextUtils.TruncateAt.END);
        headSub = Ui.text(this, show.author, 14, Ui.SUBTLE, false);
        headCount = Ui.label(this, "");
        headCount.setPadding(0, Ui.dp(this, 8), 0, 0);
        texts.addView(headTitle);
        texts.addView(headSub);
        texts.addView(headCount);
        row.addView(texts, Ui.weight(1));
        box.addView(row, Ui.matchWrap());
        ImageLoader.load(this, show.imageUrl, headArt, size);
        return box;
    }

    private View row(View convert, Episode e) {
        LinearLayout frame;
        TextView date, title, meta;
        android.widget.ProgressBar bar;
        if (convert instanceof LinearLayout && convert.getTag() instanceof Object[]) {
            frame = (LinearLayout) convert;
            Object[] h = (Object[]) frame.getTag();
            date = (TextView) h[0]; title = (TextView) h[1]; meta = (TextView) h[2];
            bar = (android.widget.ProgressBar) h[3];
        } else {
            LinearLayout card = Ui.card(this, true);
            date = Ui.label(this, "");
            title = Ui.text(this, "", 16, Ui.TEXT, true);
            title.setMaxLines(3);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            meta = Ui.text(this, "", 13, Ui.SUBTLE, false);
            bar = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(1000);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
            bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.CARD_HI));
            card.addView(date);
            card.addView(title);
            card.addView(meta);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 4));
            bl.topMargin = Ui.dp(this, 10);
            card.addView(bar, bl);
            frame = Ui.rowFrame(this, card);
            frame.setTag(new Object[]{date, title, meta, bar});
        }
        boolean done = store.played(e.audioUrl);
        date.setText(e.pubMillis > 0 ? DateUtils.formatDateTime(this, e.pubMillis,
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_YEAR | DateUtils.FORMAT_ABBREV_MONTH).toUpperCase(java.util.Locale.ROOT) : "");
        title.setText(e.title);
        title.setTextColor(done ? Ui.SUBTLE : Ui.TEXT);
        String m = e.duration;
        int pos = store.position(e.audioUrl);
        long total = durationMs(e.duration);
        PlayerService s = PlayerService.get();
        boolean now = s != null && s.episode() != null && s.episode().audioUrl.equals(e.audioUrl);
        if (now) { m = "\u25B6  Now playing"; meta.setTextColor(Ui.ACCENT); }
        else if (done) { m = "\u2713  Played" + (m.isEmpty() ? "" : "  \u00b7  " + m); meta.setTextColor(Ui.GREEN); }
        else {
            meta.setTextColor(Ui.SUBTLE);
            if (pos > 0) m = (total > 0 ? Ui.time(total - pos) + " left" : "Resume at " + Ui.time(pos));
        }
        String dl = Downloads.label(this, e.audioUrl);
        if (!dl.isEmpty()) m = m.isEmpty() ? dl : m + "  \u00b7  " + dl;
        if (lib.inQueue(e.audioUrl)) m = m.isEmpty() ? "\u2261 Up Next" : m + "  \u00b7  \u2261 Up Next";
        meta.setText(m);
        meta.setVisibility(m.isEmpty() ? View.GONE : View.VISIBLE);
        if (!done && pos > 0 && total > 0) {
            bar.setVisibility(View.VISIBLE);
            bar.setProgress((int) Math.min(1000, pos * 1000L / total));
        } else {
            bar.setVisibility(View.GONE);
        }
        return frame;
    }

    /** "1:02:03" or "12:34" back to milliseconds. */
    private static long durationMs(String d) {
        if (d == null || d.isEmpty()) return 0;
        try {
            long t = 0;
            for (String p : d.split(":")) t = t * 60 + Long.parseLong(p.trim());
            return t * 1000;
        } catch (Exception ex) {
            return 0;
        }
    }

    private void load() {
        spinner.setVisibility(View.VISIBLE);
        status.setVisibility(View.GONE);
        Net.async(new Net.Job<FeedParser.Feed>() {
            @Override public FeedParser.Feed run() throws Exception { return FeedParser.load(EpisodesActivity.this, show.feedUrl); }
        }, new Net.Callback<FeedParser.Feed>() {
            @Override public void done(FeedParser.Feed f, Exception e) {
                if (isFinishing()) return;
                spinner.setVisibility(View.GONE);
                if (f == null) {
                    status.setText("Couldn't load episodes: " + (e == null ? "unknown error" : e.getMessage()));
                    status.setVisibility(View.VISIBLE);
                    return;
                }
                store.updateMeta(show.feedUrl, f.title, f.author, f.imageUrl);
                if (!f.title.isEmpty()) headTitle.setText(f.title);
                if (!f.author.isEmpty()) headSub.setText(f.author);
                if (!f.imageUrl.isEmpty()) ImageLoader.load(EpisodesActivity.this, f.imageUrl, headArt, Ui.dp(EpisodesActivity.this, 112));
                headCount.setText(f.episodes.size() + " EPISODES");
                allEpisodes.clear();
                for (Episode ep : f.episodes) allEpisodes.add(ep.withShow(show));
                applyFilter();
                autoDownloadNewest();
                if (f.fromCache) {
                    status.setText("Offline: showing the last saved episode list.");
                    status.setVisibility(View.VISIBLE);
                } else if (episodes.isEmpty()) {
                    status.setText("This feed has no playable episodes.");
                    status.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    @Override public void onStateChanged() { adapter.notifyDataSetChanged(); }

    @Override protected void onResume() {
        super.onResume();
        if (adapter != null) adapter.notifyDataSetChanged();
        mini.attach();
        PlayerService.addListener(this);
    }

    @Override protected void onPause() {
        mini.detach();
        PlayerService.removeListener(this);
        super.onPause();
    }

    @Override public boolean onCreateOptionsMenu(Menu m) {
        boolean mine = store.isMine(show.feedUrl);
        m.add(0, 2, 0, mine ? "Following \u2713" : "Follow").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        m.add(0, 1, 1, "Refresh");
        m.add(0, 3, 2, "Show settings (speed, skip intro/outro, auto-download)");
        m.add(0, 4, 3, lib.hidePlayed() ? "Show played episodes" : "Hide played episodes");
        m.add(0, 5, 4, "Mark all played");
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) { load(); return true; }
        if (item.getItemId() == 3) { showSettings(); return true; }
        if (item.getItemId() == 4) { lib.setHidePlayed(!lib.hidePlayed()); applyFilter(); invalidateOptionsMenu(); return true; }
        if (item.getItemId() == 5) {
            Ui.confirm(this, "Mark all played?", "Every episode of this show will be marked as played.", "Mark played", new Runnable() {
                @Override public void run() { for (Episode e : allEpisodes) store.setPlayed(e.audioUrl, true); applyFilter(); }
            });
            return true;
        }
        if (item.getItemId() == 2) {
            store.setMine(show.feedUrl, !store.isMine(show.feedUrl));
            invalidateOptionsMenu();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override public boolean onNavigateUp() { finish(); return true; }
}
