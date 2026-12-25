package app.kosherpods;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.util.List;

/** Moving over from Pocket Casts: how to get the file, what is in it, and then what came over. */
public class ImportActivity extends Base {
    /** Goes on when the screen is turned or left, so it doesn't belong to one copy of this page. */
    private static final class Work {
        PocketCasts.Found found;
        PocketCasts.Result result;
        boolean busy;
        String error;
        int done, of;
    }

    private static Work work = new Work();
    /** The page on the screen now, if any. */
    private static ImportActivity open;

    static boolean running() { return work.busy; }

    private LinearLayout box;
    private Ui.Page scroll;
    private TextView count;

    @Override protected int tab() { return NavBar.LIBRARY; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout page = Ui.vertical(this);
        page.addView(topBar("Import from Pocket Casts"), Ui.matchWrap());
        scroll = new Ui.Page(this);
        box = Ui.vertical(this);
        box.setPadding(0, 0, 0, Ui.dp(this, 24));
        scroll.addView(box);
        page.addView(scroll, Ui.fill());
        frame(page, true, !Ui.compact(this));
        open = this;
        if (b == null && !work.busy) {
            work = new Work();
            if (lib.importLeft() > 0) work.error = "The last import was cut off before it finished. Choose the same file again to bring over the rest. Nothing comes over twice.";
        }
        fill();
        if (b == null) shared(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); shared(i); }

    @Override protected void onDestroy() { if (open == this) open = null; super.onDestroy(); }

    /** A file sent here from Pocket Casts itself. */
    private void shared(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        Object u;
        try { u = i.getParcelableExtra(Intent.EXTRA_STREAM); } catch (RuntimeException e) { return; }        // any app can send something unreadable
        if (u instanceof Uri) read((Uri) u);
    }

    private static void show() { if (open != null && !open.isDestroyed()) open.fill(); }

    private void pick() {
        try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1); }
        catch (android.content.ActivityNotFoundException e) { Ui.toast(this, "This phone has no file picker"); }
    }

    @Override protected void onActivityResult(int what, int result, Intent d) {
        super.onActivityResult(what, result, d);
        if (result == RESULT_OK && d != null && d.getData() != null) read(d.getData());
    }

    private void read(final Uri u) {
        if (work.busy || !"content".equals(u.getScheme())) return;          // not a path, which could point at this app's own files
        final Work w = work = new Work();
        final android.content.Context app = getApplicationContext();
        final android.content.ContentResolver from = getContentResolver();
        w.busy = true;
        fill();
        Net.async(() -> {
            try (InputStream in = from.openInputStream(u)) { return PocketCasts.read(app, in); }
        }, (f, e) -> {
            w.busy = false;
            w.found = f;
            if (e instanceof PocketCasts.TooLarge) w.error = "That file is too large, or this phone doesn't have enough free space to open it.";
            else if (e != null) w.error = new Store(app).shows().isEmpty() ? "The list of allowed shows isn't here yet. Connect to the internet and try again."
                    : "That isn't a file from Pocket Casts, or it is damaged. Choose the zip or OPML file it made.";
            else if (f.subs.isEmpty()) { w.found = null; w.error = "There are no shows in that file."; }
            show();
        });
    }

    private void bring() {
        final Work w = work;
        if (w.busy || w.found == null) return;
        final android.content.Context app = getApplicationContext();
        w.busy = true;
        fill();
        new Thread(() -> {                           // may take minutes, so not on the threads that load pictures
            PocketCasts.Result r = null;
            try {
                r = PocketCasts.bring(app, w.found, (n, of) -> Net.MAIN.post(() -> { w.done = Math.max(w.done, n); w.of = of; if (open != null) open.counted(); }));
            } catch (Throwable ignored) {
            }
            final PocketCasts.Result got = r;
            Net.MAIN.post(() -> {
                w.busy = false;
                w.result = got;
                if (got == null) new Library(app).setImportLeft(0);        // told here and now
                if (got == null) w.error = "Something went wrong part of the way. It is safe to import the same file again.";
                show();
            });
        }, "import").start();
    }

    private void counted() { if (count != null) count.setText(work.of == 0 ? "" : work.done + " of " + Ui.count(work.of, "show")); }

    // ---- the page ----

    private void fill() {
        box.removeAllViews();
        count = null;
        main = null;
        Work w = work;
        if (w.busy) {
            box.addView(Ui.message(this, R.drawable.ic_podcasts, w.found == null ? "Reading the file\u2026" : "Finding your episodes\u2026",
                    w.found == null ? "Looking for your shows on the allowed list." : "Each show's feed is checked, so this can take a few minutes. You can leave this page, but keep the app open.", null, null));
            count = Ui.text(this, "", 15, Ui.TEXT, Ui.BOLD);
            Ui.centered(count);
            box.addView(count, Ui.matchWrap());
            counted();
        } else if (w.result != null) finished(w.found, w.result);
        else if (w.found != null) preview(w.found);
        else start(w.error);
        scroll.scrollTo(0, 0);
        box.post(this::focusHome);
    }

    private void start(String error) {
        if (error != null) line(R.drawable.ic_error, error);
        head("Everything");
        words("In Pocket Casts open Profile, then Help & Feedback. Tap the three dots at the top and choose Export database. Send it to Ta Shma, or save the zip file and choose it here.\n\nBrings your shows, places in episodes, Up Next, starred, history and playlists.");
        head("Only your shows");
        words("In Pocket Casts open Profile, Settings, Import & Export OPML, and save the file.");
        words("Only shows on the allowed list come over. You'll see which ones before anything changes.");
        button("Choose the file", this::pick);
        main = null;                                 // the keypad starts at the explanation, not below it
    }

    private void preview(PocketCasts.Found f) {
        List<PocketCasts.Sub> yes = f.follow();
        List<String> no = f.leftOut();
        head("Ready to bring over");
        line(R.drawable.ic_podcasts, Ui.count(yes.size(), "show") + " to follow");
        if (f.whole) numbers(f.going(), f.done(), f.queued(), f.starred(), f.lists());
        boolean any = !yes.isEmpty() || f.going() + f.done() + f.queued() + f.starred() + f.lists() > 0;
        if (any) button("Import", this::bring);
        else { words("None of these shows are on the allowed list."); button("Choose another file", this::pick); }
        leftOut(no);
        if (yes.isEmpty()) return;
        head("Coming over");
        StringBuilder b = new StringBuilder();
        for (PocketCasts.Sub s : yes) b.append(b.length() == 0 ? "" : "\n").append(s.show.name());
        words(b.toString());
    }

    private void finished(PocketCasts.Found f, PocketCasts.Result r) {
        head("All done");
        line(R.drawable.ic_check_circle_fill, "Following " + Ui.count(r.shows, "show"));
        if (f.whole) numbers(r.going, r.done, r.queued, r.starred, r.lists);
        button("Go to Library", () -> goTab(NavBar.LIBRARY, false));
        if (!r.unreached.isEmpty()) {
            head("Couldn't be reached");
            words("The episodes of these shows didn't come over. Import the same file again later to add them.\n\n" + android.text.TextUtils.join("\n", r.unreached));
        }
        if (r.missing > 0) words(Ui.count(r.missing, "episode") + (r.missing == 1 ? " is" : " are") + " no longer in the show's feed, so " + (r.missing == 1 ? "it" : "they") + " couldn't come over.");
        leftOut(f.leftOut());
    }

    private void numbers(int going, int done, int queued, int starred, int lists) {
        if (going > 0) line(R.drawable.ic_schedule, "Your place in " + Ui.count(going, "episode"));
        if (done > 0) line(R.drawable.ic_check, Ui.count(done, "episode") + " marked played");
        if (queued > 0) line(R.drawable.ic_playlist_play, Ui.count(queued, "episode") + " in Up Next");
        if (starred > 0) line(R.drawable.ic_bookmark, Ui.count(starred, "starred episode") + ", in Saved");
        if (lists > 0) line(R.drawable.ic_library_music, Ui.count(lists, "playlist"));
    }

    private void leftOut(List<String> no) {
        if (no.isEmpty()) return;
        head("Not on the allowed list: " + no.size());
        words("These stay behind.\n\n" + android.text.TextUtils.join("\n", no));
    }

    private void head(String s) {
        TextView t = Ui.text(this, s, 16, Ui.TEXT, Ui.BOLD);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        t.setPadding(Ui.edge(this), Ui.dp(this, box.getChildCount() == 0 ? 6 : 20), Ui.edge(this), Ui.dp(this, 6));
        box.addView(t);
    }

    private void words(String s) {
        TextView t = Ui.text(this, s, 14, Ui.SUBTLE, Ui.REGULAR);
        t.setLineSpacing(0, 1.3f);
        t.setPadding(Ui.edge(this), Ui.dp(this, 4), Ui.edge(this), Ui.dp(this, 4));
        t.setFocusable(true);                        // lets the arrow keys reach and scroll it
        t.setForeground(Ui.focus(this, 8));
        box.addView(t, Ui.matchWrap());
    }

    private void line(int icon, String label) {
        LinearLayout l = Ui.horizontal(this);
        l.setPadding(Ui.edge(this), Ui.dp(this, 7), Ui.edge(this), Ui.dp(this, 7));
        ImageView i = Ui.icon(this, icon, 22, Ui.SUBTLE);
        l.addView(i);
        l.addView(Ui.text(this, label, 15, Ui.TEXT, Ui.MEDIUM), Ui.margins(this, Ui.weight(1), 14, 0, 0, 0));
        box.addView(l, Ui.matchWrap());
    }

    private TextView main;

    private void button(String s, Runnable r) {
        main = Ui.primary(this, s, v -> r.run());
        box.addView(main, Ui.margins(this, Ui.matchWrap(), 16, 14, 16, 6));
    }

    /** OK on the keypad goes straight to the button. */
    @Override protected View home() { return main != null && main.isShown() ? main : super.home(); }
}
