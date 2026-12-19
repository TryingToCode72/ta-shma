package app.kosherpods;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Home screen: followed shows, and a searchable list of every allowed show. Nothing else. */
public class MainActivity extends Activity {
    private Store store;
    private final List<Show> all = new ArrayList<>();
    private final List<Show> shows = new ArrayList<>();
    private BaseAdapter adapter;
    private TextView empty, status;
    private EditText search;
    private Button tabMine, tabAll;
    private boolean showingAll;
    private MiniPlayer mini;
    private boolean syncing;
    private ListView listView;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        PlayerService.createChannel(this);
        // Android 13+ (Dumber OS is Android 14): player notification and lock-screen controls need this.
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
        }
        setTitle("");

        LinearLayout root = Ui.vertical(this, 0);
        LinearLayout head = Ui.vertical(this, 0);
        int hp = Ui.dp(this, 18);
        head.setPadding(hp, 0, hp, Ui.dp(this, 6));
        status = Ui.label(this, "");
        head.addView(status);
        head.addView(Ui.heading(this, "Ta Shma"));
        // segmented control
        LinearLayout tabs = Ui.horizontal(this);
        tabs.setBackground(Ui.round(this, Ui.CARD, 22));
        int tp = Ui.dp(this, 4);
        tabs.setPadding(tp, tp, tp, tp);
        tabMine = Ui.button(this, "My shows");
        tabAll = Ui.button(this, "All allowed");
        tabs.addView(tabMine, Ui.weight(1));
        tabs.addView(tabAll, Ui.weight(1));
        LinearLayout.LayoutParams tlp = Ui.matchWrap();
        tlp.topMargin = Ui.dp(this, 14);
        head.addView(tabs, tlp);
        search = Ui.field(this, Ui.keypad(this) ? "Search (press *)" : "Search allowed shows");
        LinearLayout.LayoutParams slp = Ui.matchWrap();
        slp.topMargin = Ui.dp(this, 10);
        head.addView(search, slp);
        root.addView(head, Ui.matchWrap());

        ListView list = new ListView(this);
        Ui.styleList(this, list);
        list.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        empty = Ui.text(this, "", 16, Ui.SUBTLE, false);
        empty.setGravity(Gravity.CENTER);
        int ep = Ui.dp(this, 32);
        empty.setPadding(ep, ep, ep, ep);
        root.addView(empty, Ui.matchWrap());
        root.addView(list, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        mini = new MiniPlayer(this);
        root.addView(mini.view, Ui.matchWrap());
        setContentView(root);

        tabMine.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showingAll = false; refresh(); }
        });
        tabAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showingAll = true; refresh(); }
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { filter(); }
            @Override public void afterTextChanged(Editable e) { }
        });

        adapter = new BaseAdapter() {
            @Override public int getCount() { return shows.size(); }
            @Override public Object getItem(int i) { return shows.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convert, ViewGroup parent) {
                return showRow(MainActivity.this, convert, shows.get(i));
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
                Intent i = new Intent(MainActivity.this, EpisodesActivity.class);
                i.putExtra("feed", shows.get(pos).feedUrl);
                startActivity(i);
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> a, View v, int pos, long id) {
                showMenu(shows.get(pos));
                return true;
            }
        });
        showingAll = store.myShows().isEmpty();
        listView = list;
        list.requestFocus();
    }

    private void showMenu(final Show s) {
        final boolean mine = store.isMine(s.feedUrl);
        new android.app.AlertDialog.Builder(this).setTitle(s.title)
                .setItems(new String[]{mine ? "Remove from My shows" : "Add to My shows", "Block this show on this phone"},
                        new android.content.DialogInterface.OnClickListener() {
                            @Override public void onClick(android.content.DialogInterface d, int which) {
                                if (which == 0) { store.setMine(s.feedUrl, !mine); refresh(); return; }
                                Ui.withPin(MainActivity.this, new Runnable() {
                                    @Override public void run() {
                                        Ui.confirm(MainActivity.this, "Block show?",
                                                "\u201c" + s.title + "\u201d will no longer be allowed on this phone.", "Block", new Runnable() {
                                                    @Override public void run() {
                                                        store.remove(s.feedUrl);
                                                        PlayerService ps = PlayerService.get();
                                                        if (ps != null && ps.show() != null && !store.isAllowed(ps.show().feedUrl))
                                                            ps.stopPlayback();
                                                        refresh();
                                                    }
                                                });
                                    }
                                });
                            }
                        }).show();
    }

    /** One list row: a card with artwork, title, host and a status pill. Shared with the search screen. */
    static View showRow(Activity a, View convert, Show s) {
        LinearLayout frame;
        ImageView img;
        TextView title, sub, pill;
        if (convert instanceof LinearLayout && convert.getTag() instanceof Object[]) {
            frame = (LinearLayout) convert;
            Object[] h = (Object[]) frame.getTag();
            img = (ImageView) h[0];
            title = (TextView) h[1];
            sub = (TextView) h[2];
            pill = (TextView) h[3];
        } else {
            LinearLayout card = Ui.card(a, false);
            img = new ImageView(a);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.roundCorners(a, img, 12);
            int size = Ui.dp(a, 60);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.rightMargin = Ui.dp(a, 14);
            card.addView(img, lp);
            LinearLayout texts = Ui.vertical(a, 0);
            title = Ui.text(a, "", 16, Ui.TEXT, true);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            sub = Ui.text(a, "", 13, Ui.SUBTLE, false);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            sub.setPadding(0, Ui.dp(a, 2), 0, 0);
            pill = Ui.pill(a, "FOLLOWING", Ui.ACCENT, 0x26FFB020);
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            pl.topMargin = Ui.dp(a, 6);
            texts.addView(title);
            texts.addView(sub);
            texts.addView(pill, pl);
            card.addView(texts, Ui.weight(1));
            TextView chevron = Ui.text(a, "\u203A", 26, Ui.SUBTLE, false);
            chevron.setPadding(Ui.dp(a, 8), 0, 0, 0);
            card.addView(chevron);
            frame = Ui.rowFrame(a, card);
            frame.setTag(new Object[]{img, title, sub, pill});
        }
        title.setText(s.title.isEmpty() ? s.feedUrl : s.title);
        sub.setText(s.prevetted ? "24six ✓ · " + s.author : s.author);
        sub.setVisibility(s.author.isEmpty() ? View.GONE : View.VISIBLE);
        pill.setVisibility(new Store(a).isMine(s.feedUrl) ? View.VISIBLE : View.GONE);
        ImageLoader.load(a, s.imageUrl, img, Ui.dp(a, 60));
        return frame;
    }

    private void refresh() {
        all.clear();
        all.addAll(showingAll ? store.shows() : store.myShows());
        styleTab(tabMine, !showingAll);
        styleTab(tabAll, showingAll);
        tabAll.setText("All allowed \u00b7 " + store.shows().size());
        filter();
        updateStatus();
    }

    private void styleTab(Button b, boolean on) {
        b.setBackground(Ui.round(this, on ? Ui.CARD_HI : 0x00000000, 18));
        b.setTextColor(on ? Ui.TEXT : Ui.SUBTLE);
    }

    private void filter() {
        String q = search.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
        shows.clear();
        for (Show s : all) {
            if (q.isEmpty() || s.title.toLowerCase(java.util.Locale.ROOT).contains(q)
                    || s.author.toLowerCase(java.util.Locale.ROOT).contains(q)) shows.add(s);
        }
        adapter.notifyDataSetChanged();
        if (!shows.isEmpty()) empty.setVisibility(View.GONE);
        else {
            empty.setVisibility(View.VISIBLE);
            if (!q.isEmpty()) empty.setText("No allowed show matches \u201c" + q + "\u201d.");
            else if (showingAll) empty.setText(syncing ? "Downloading the allowed list\u2026" : "The allowed list is empty. Check your connection and tap \u22ee \u2192 Sync list now.");
            else empty.setText("You aren't following any shows yet.\n\nOpen \u201cAll allowed\u201d, pick a show, and tap Follow.");
        }
    }

    private void updateStatus() {
        long t = store.lastSync();
        if (syncing) status.setText("SYNCING\u2026");
        else if (t == 0) status.setText("NOT SYNCED YET");
        else status.setText(("Synced " + android.text.format.DateUtils.getRelativeTimeSpanString(t)).toUpperCase(java.util.Locale.ROOT));
    }

    private void sync(final boolean manual) {
        if (syncing) return;
        syncing = true;
        updateStatus();
        Net.async(new Net.Job<Integer>() {
            @Override public Integer run() throws Exception { return Sync.run(MainActivity.this); }
        }, new Net.Callback<Integer>() {
            @Override public void done(Integer n, Exception e) {
                syncing = false;
                if (isFinishing()) return;
                if (e != null && manual) Ui.toast(MainActivity.this, "Couldn't sync the list: " + e.getMessage());
                else if (e == null && manual) Ui.toast(MainActivity.this, "Allowed list updated: " + n + " shows");
                PlayerService ps = PlayerService.get();
                if (ps != null && ps.show() != null && !store.isAllowed(ps.show().feedUrl)) ps.stopPlayback();
                refresh();
            }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        if (Sync.due(this)) sync(false);
        mini.attach();
    }

    @Override protected void onPause() {
        mini.detach();
        super.onPause();
    }

    /** Keypad: left/right switch tabs, * search, # sync now. */
    @Override public boolean onKeyDown(int code, android.view.KeyEvent e) {
        boolean inList = listView != null && listView.hasFocus();
        if (inList && code == android.view.KeyEvent.KEYCODE_DPAD_LEFT && showingAll) { showingAll = false; refresh(); return true; }
        if (inList && code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT && !showingAll) { showingAll = true; refresh(); return true; }
        if (code == android.view.KeyEvent.KEYCODE_STAR) { search.requestFocus(); return true; }
        if (code == android.view.KeyEvent.KEYCODE_POUND) { sync(true); return true; }
        return super.onKeyDown(code, e);
    }

    @Override public boolean onCreateOptionsMenu(Menu m) {
        m.add(0, 1, 0, "Add show").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        m.add(0, 4, 1, "Up Next");
        m.add(0, 5, 2, "Downloads");
        m.add(0, 6, 3, "Playback settings");
        m.add(0, 3, 4, "Sync list now");
        m.add(0, 2, 5, "PIN lock");
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            Ui.withPin(this, new Runnable() {
                @Override public void run() {
                    startActivity(new Intent(MainActivity.this, AddShowActivity.class).putExtra("unlocked", true));
                }
            });
            return true;
        }
        if (item.getItemId() == 3) { sync(true); return true; }
        if (item.getItemId() == 4) { startActivity(new Intent(this, QueueActivity.class)); return true; }
        if (item.getItemId() == 5) { startActivity(new Intent(this, DownloadsActivity.class)); return true; }
        if (item.getItemId() == 6) { startActivity(new Intent(this, PlaybackSettingsActivity.class)); return true; }
        if (item.getItemId() == 2) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
