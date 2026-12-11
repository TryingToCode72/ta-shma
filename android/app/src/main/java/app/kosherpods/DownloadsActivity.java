package app.kosherpods;

import java.util.List;

/** Downloaded (and downloading) episodes, playable offline. */
public class DownloadsActivity extends QueueActivity {
    @Override protected boolean downloadsMode() { return true; }

    @Override protected String heading() { return "Downloads"; }

    @Override protected String emptyText() {
        return "No downloads yet.\n\nOn any episode, press and hold and choose “Download”. Downloaded episodes play without internet.";
    }

    @Override protected List<Episode> load() {
        List<Episode> d = lib.downloads();
        // drop records whose file and download are both gone
        for (int i = d.size() - 1; i >= 0; i--) {
            if (Downloads.state(this, d.get(i).audioUrl) == Downloads.NONE) { lib.removeDownload(d.get(i).audioUrl); d.remove(i); }
        }
        return d;
    }
}
