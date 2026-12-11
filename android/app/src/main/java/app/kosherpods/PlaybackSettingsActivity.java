package app.kosherpods;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ListView;

/** Global playback and download options, Pocket Casts style. One list, D-pad friendly. */
public class PlaybackSettingsActivity extends Activity {
    private Library lib;
    private ArrayAdapter<String> adapter;
    private static final int[] SKIPS = {5, 10, 15, 20, 30, 45, 60, 90, 120};

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        lib = new Library(this);
        setTitle("Playback settings");
        if (getActionBar() != null) { getActionBar().setDisplayHomeAsUpEnabled(true); getActionBar().setElevation(0); }
        ListView list = new ListView(this);
        Ui.styleList(this, list);
        adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        list.setBackgroundColor(Ui.BG);
        setContentView(list);
        refresh();
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) { pick(pos); }
        });
    }

    private String onOff(boolean b) { return b ? "On" : "Off"; }

    private void refresh() {
        adapter.clear();
        adapter.add("Skip back: " + lib.skipBackSec() + " s");
        adapter.add("Skip forward: " + lib.skipFwdSec() + " s");
        adapter.add("Default speed: " + Pickers.speed(lib.defaultSpeed()));
        adapter.add("Volume boost: " + onOff(lib.boost()));
        adapter.add("Trim silence: " + onOff(lib.trimSilence()));
        adapter.add("Auto-play Up Next: " + onOff(lib.autoPlayNext()));
        adapter.add("Download on Wi-Fi only: " + onOff(lib.wifiOnly()));
        adapter.add("Delete downloads when played: " + onOff(lib.deleteWhenPlayed()));
        adapter.add("Hide played episodes: " + onOff(lib.hidePlayed()));
        adapter.notifyDataSetChanged();
    }

    private void pick(int pos) {
        switch (pos) {
            case 0: Pickers.seconds(this, "Skip back", lib.skipBackSec(), SKIPS, new Pickers.IntPick() {
                @Override public void pick(int s) { lib.setSkipBackSec(s); refresh(); } }); break;
            case 1: Pickers.seconds(this, "Skip forward", lib.skipFwdSec(), SKIPS, new Pickers.IntPick() {
                @Override public void pick(int s) { lib.setSkipFwdSec(s); refresh(); } }); break;
            case 2: Pickers.speed(this, "Default speed", lib.defaultSpeed(), null, new Pickers.FloatPick() {
                @Override public void pick(float s) { if (s > 0) lib.setDefaultSpeed(s); refresh(); } }); break;
            case 3: lib.setBoost(!lib.boost()); break;
            case 4: lib.setTrimSilence(!lib.trimSilence()); break;
            case 5: lib.setAutoPlayNext(!lib.autoPlayNext()); break;
            case 6: lib.setWifiOnly(!lib.wifiOnly()); break;
            case 7: lib.setDeleteWhenPlayed(!lib.deleteWhenPlayed()); break;
            case 8: lib.setHidePlayed(!lib.hidePlayed()); break;
        }
        refresh();
    }

    @Override public boolean onOptionsItemSelected(android.view.MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }
}
