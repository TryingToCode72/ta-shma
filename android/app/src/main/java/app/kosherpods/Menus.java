package app.kosherpods;

import android.app.Activity;
import android.content.Intent;

/** The "more" menus for episodes and shows. */
final class Menus {
    private static final Runnable NOTHING = () -> { };

    static void toggleQueue(Activity a, Episode e) {
        Library lib = new Library(a);
        final java.util.List<Episode> before = lib.queue();
        final boolean was = lib.inQueue(e.audioUrl);
        if (was) lib.dequeue(e.audioUrl); else { lib.enqueue(e, false); Downloads.queue(a); }
        final Runnable back = lib.undoer(before);
        Ui.snack(a, was ? "Removed from Up Next" : "Added to Up Next", "Undo", () -> { back.run(); if (a instanceof Base) ((Base) a).onDownloads(); });
    }

    /** Marks one as played, with everything that hearing it to the end would do, or as unplayed. Undo puts it all back. */
    static void played(final Activity a, final Episode e, final boolean done, final Runnable changed) {
        final Store store = new Store(a);
        final Library lib = new Library(a);
        final PlayerService p = PlayerService.get();
        final int at = Rows.isCurrent(e) && p.position() > 0 ? p.position() : store.position(e.audioUrl);
        final java.util.List<Episode> before = lib.queue();
        final Runnable[] back = {NOTHING};
        final boolean file = done && lib.deleteWhenPlayed() && !lib.isSaved(e.audioUrl) && Downloads.state(a, e.audioUrl) == Downloads.DONE;
        if (done && Rows.isCurrent(e)) {
            if (file) back[0] = Downloads.aside(a, java.util.Collections.singletonList(e));         // before the player deletes it
            p.markPlayed();
        }
        else {
            store.setPlayed(e.audioUrl, done);
            if (!done && Rows.isCurrent(e)) p.unmark(0);
            if (done) lib.dequeue(e.audioUrl);
            if (file) back[0] = Downloads.aside(a, java.util.Collections.singletonList(e));
        }
        final Runnable requeue = lib.undoer(before);
        changed.run();
        Ui.snack(a, done ? "Marked as played" : "Marked as unplayed", "Undo", () -> {
            store.setPlayed(e.audioUrl, !done);
            if (at > 0 && done) store.setPosition(e.audioUrl, at);
            if (done && Rows.isCurrent(e)) PlayerService.get().unmark(at);
            if (done && has(before, e) && !Rows.isCurrent(e)) requeue.run();
            back[0].run();
            changed.run();
        });
    }

    static void toggleDownload(final Activity a, final Episode e) {
        int dl = Downloads.state(a, e.audioUrl);
        if (dl == Downloads.NONE || dl == Downloads.FAILED) {
            Library lib = new Library(a);
            if (!Downloads.start(a, e)) Ui.toast(a, "Couldn't start the download");
            else if (lib.wifiOnly() && Downloads.online(a) && !Downloads.onWifi(a)) mobile(a, e);
            else Ui.toast(a, Downloads.online(a) ? "Downloading" : "Will download when you're online");
        } else {
            final Runnable back = dl == Downloads.DONE ? Downloads.aside(a, java.util.Collections.singletonList(e)) : () -> Downloads.start(a, e);
            if (dl != Downloads.DONE) Downloads.delete(a, e.audioUrl);
            Ui.snack(a, dl == Downloads.DONE ? "Download deleted" : "Download cancelled", "Undo", () -> { back.run(); if (a instanceof Base) ((Base) a).onDownloads(); });
        }
    }

    /** On mobile data with "Wi-Fi only" on: it is in line already, but may go now. */
    private static void mobile(final Activity a, final Episode e) {
        new Sheet(a).title("You're not on Wi-Fi")
                .row(R.drawable.ic_wifi, "Wait for Wi-Fi", () -> Ui.toast(a, "Will download on Wi-Fi"))
                .row(R.drawable.ic_download, "Download now on mobile data", () -> { Downloads.now(a, e); Ui.toast(a, "Downloading"); }).show();
    }

    /** The heart, wherever it is. */
    static void toggleSaved(final Activity a, final Episode e) {
        Library lib = new Library(a);
        boolean on = !lib.isSaved(e.audioUrl);
        final java.util.List<Episode> before = lib.saved();
        lib.setSaved(e, on);
        if (on && lib.downloadSaved()) Downloads.start(a, e);
        if (on) { Ui.toast(a, "Saved to your library"); return; }
        Ui.snack(a, "Removed from Saved", "Undo", () -> { lib.setSavedList(before, e); if (a instanceof Base) ((Base) a).onDownloads(); });
    }

    static void episode(final Activity a, final Episode e, Runnable changedOrNull) {
        final Runnable changed = changedOrNull == null ? NOTHING : changedOrNull;
        final Store store = new Store(a);
        final Library lib = new Library(a);
        final boolean done = store.played(e.audioUrl), queued = lib.inQueue(e.audioUrl), saved = lib.isSaved(e.audioUrl);
        final int dl = Downloads.state(a, e.audioUrl);
        Sheet s = new Sheet(a).header(e.art(), e.title, e.showTitle);
        // the number keys must mean the same for every episode, so the first place is never left out
        if (Rows.isCurrent(e)) s.numbered(1).row(R.drawable.ic_replay, "Start from the beginning", () -> { PlayerService p = PlayerService.get(); if (p != null) { p.seekTo(0); p.keepGoing(); } });
        else s.numbered(1).row(R.drawable.ic_playlist_play, "Play next", () -> {
            final java.util.List<Episode> before = lib.queue();
            lib.enqueue(e, true);
            Downloads.queue(a);
            changed.run();
            final Runnable back = lib.undoer(before);
            Ui.snack(a, "Playing next", "Undo", () -> { back.run(); changed.run(); });
        });
        s.numbered(2).row(queued ? R.drawable.ic_remove : R.drawable.ic_playlist_add, queued ? "Remove from Up Next" : "Add to Up Next", () -> { toggleQueue(a, e); changed.run(); });
        s.numbered(3).row(saved ? R.drawable.ic_favorite_fill : R.drawable.ic_favorite, saved ? "Remove from Saved" : "Save episode", () -> {
            toggleSaved(a, e);
            changed.run();
        });
        s.numbered(4).row(dl == Downloads.DONE ? R.drawable.ic_delete : R.drawable.ic_download,
                dl == Downloads.DONE ? "Delete download" : dl == Downloads.RUNNING || dl == Downloads.QUEUED ? "Cancel download" : "Download",
                () -> { toggleDownload(a, e); changed.run(); });
        if (Ui.compact(a) && !(a instanceof EpisodeActivity)) s.numbered(7).row(R.drawable.ic_description, "Episode details", () -> EpisodeActivity.open(a, e));        // in sight without scrolling
        s.numbered(5).row(R.drawable.ic_check_circle, done ? "Mark as unplayed" : "Mark as played", () -> played(a, e, !done, changed));
        if (a instanceof EpisodesActivity) {
            final java.util.List<Episode> older = ((EpisodesActivity) a).older(e);
            if (!older.isEmpty()) s.row(R.drawable.ic_done_all, "Mark all older ones as played", () -> {
                final java.util.List<Episode> marked = store.setAllPlayed(older, true);
                final Runnable back = Downloads.played(a, marked);
                changed.run();
                Ui.snack(a, Ui.count(marked.size(), "episode") + " marked as played", "Undo", () -> { store.setAllPlayed(marked, false); back.run(); changed.run(); });
            });
        }
        if (Downloads.waitsForWifi(a, e.audioUrl)) s.row(R.drawable.ic_download, "Download now on mobile data", () -> { Downloads.now(a, e); Ui.toast(a, "Downloading"); changed.run(); });
        s.numbered(6).row(R.drawable.ic_library_music, "Add to playlist\u2026", () -> playlist(a, e, changed));
        if (a instanceof EpisodesActivity) {
            final java.util.List<Episode> rest = ((EpisodesActivity) a).after(e);
            if (!rest.isEmpty()) {
                s.numbered(8).row(R.drawable.ic_format_list_bulleted, "Play from here on", () -> {
                    final java.util.List<Episode> before = lib.queue();
                    lib.enqueueAll(rest.subList(0, Math.min(30, rest.size())), true);
                    Rows.play(a, e);
                    Ui.snack(a, Ui.count(Math.min(30, rest.size()), "episode") + " follow in Up Next", "Undo", lib.undoer(before));
                });
                s.numbered(9).row(R.drawable.ic_playlist_add, "Queue this and the next " + Math.min(5, rest.size()), () -> {
                    final java.util.List<Episode> before = lib.queue();
                    java.util.List<Episode> six = new java.util.ArrayList<>(rest.subList(0, Math.min(5, rest.size())));
                    six.add(0, e);
                    lib.enqueueAll(six, false);
                    Downloads.queue(a);
                    changed.run();
                    final Runnable back = lib.undoer(before);
                    Ui.snack(a, "Added to Up Next", "Undo", () -> { back.run(); changed.run(); });
                });
            }
        }
        if (!Ui.compact(a) && !(a instanceof EpisodeActivity)) s.row(R.drawable.ic_description, "Episode details", () -> EpisodeActivity.open(a, e));
        if (!(a instanceof EpisodesActivity)) s.row(R.drawable.ic_podcasts, "Go to show", () -> { Show sh = store.find(e.feedUrl); if (sh != null) Rows.open(a, sh); });
        if (!done && store.position(e.audioUrl) > 0 && !lib.dropped().contains(e.audioUrl)) s.row(R.drawable.ic_visibility_off, "Take off Continue listening", () -> drop(a, e, changed));
        if (has(lib.history(), e)) s.row(R.drawable.ic_history, "Remove from history", () -> {
            final java.util.List<Episode> before = lib.history();
            lib.removeHistory(e.audioUrl);
            changed.run();
            Ui.snack(a, "Removed from history", "Undo", () -> { lib.setHistory(before); changed.run(); });
        });
        s.row(R.drawable.ic_share, "Share", () -> share(a, e, 0));
        s.show();
    }

    static void drop(final Activity a, final Episode e, final Runnable changed) {
        final Library lib = new Library(a);
        lib.setDropped(e.audioUrl, true);
        changed.run();
        Ui.snack(a, "Taken off Continue listening", "Undo", () -> { lib.setDropped(e.audioUrl, false); changed.run(); });
    }

    /** Pick a playlist, or start one. */
    static void playlist(final Activity a, final Episode e, final Runnable changed) {
        final Library lib = new Library(a);
        Sheet s = new Sheet(a).title("Add to playlist");
        for (final String[] l : lib.playlists()) s.row(R.drawable.ic_library_music, l[1], lib.playlist(l[0]).size() + "  ", false, () -> {
            Ui.toast(a, lib.addToPlaylist(l[0], e) ? "Added to " + l[1] : "Already in " + l[1]);
            changed.run();
        });
        s.row(R.drawable.ic_add, "New playlist", () -> Ui.ask(a, "New playlist", "Name", "", "Create", name -> {
            lib.addToPlaylist(lib.newPlaylist(name), e);
            Ui.toast(a, "Added to " + name);
            changed.run();
        }));
        s.show();
    }

    private static boolean has(java.util.List<Episode> l, Episode e) {
        for (Episode x : l) if (x.audioUrl.equals(e.audioUrl)) return true;
        return false;
    }

    /** Shares the episode's web page if it has one, else the audio. fromMs links to that moment of the audio. */
    static void share(final Activity a, final Episode e, final long fromMs) {
        Net.async(() -> e.link.isEmpty() && e.cut ? Notes.full(a, e) : e, (x, err) -> {
            if (a.isFinishing()) return;
            share(a, e.title + " \u2013 " + e.showTitle + (fromMs > 0 && e.link.isEmpty() ? " (from " + Ui.time(fromMs) + ")" : ""), fromMs > 0 ? (e.link.isEmpty() ? "" : e.link + "\nFrom " + Ui.time(fromMs) + ": ") + e.audioUrl.replaceFirst("#.*", "") + "#t=" + fromMs / 1000 : e.link.isEmpty() ? e.audioUrl : e.link);        // browsers start the audio there
        });
    }

    /** Shares the show's web page if its feed names one. */
    static void shareShow(final Activity a, final Show s) {
        Net.async(() -> { FeedParser.Feed f = FeedParser.cached(a, s.feedUrl); return f == null ? "" : f.link; }, (link, err) -> {
            if (!a.isFinishing()) share(a, s.name(), link == null || link.isEmpty() ? s.feedUrl : link);
        });
    }

    static void share(Activity a, String title, String url) {
        a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, title.isEmpty() ? url : title + "\n" + url), "Share"));
    }

    static void show(final Activity a, final Show s, Runnable changedOrNull) {
        final Runnable changed = changedOrNull == null ? NOTHING : changedOrNull;
        final Store store = new Store(a);
        boolean mine = store.isMine(s);
        final Library lib = new Library(a);
        Sheet m = new Sheet(a).header(s.imageUrl, s.name(), Rows.host(s))
                .row(mine ? R.drawable.ic_check_circle_fill : R.drawable.ic_add_circle, mine ? "Unfollow" : "Follow", () -> Rows.toggleFollow(a, s, changed))
                .row(R.drawable.ic_podcasts, "Go to show", () -> Rows.open(a, s));
        if (mine) {
            final boolean top = lib.pinned().contains(s.key());
            m.row(top ? R.drawable.ic_bookmark_fill : R.drawable.ic_bookmark, top ? "Unpin" : "Pin to the top of the Library", () -> { lib.setPinned(s, !top); changed.run(); });
        } else m.row(R.drawable.ic_visibility_off, "Don't suggest this show", () -> {
            lib.setNotFor(s, true);
            changed.run();
            Ui.snack(a, "Won't be suggested again", "Undo", () -> { lib.setNotFor(s, false); changed.run(); });
        });
        host(a, m, s);
        m.row(R.drawable.ic_share, "Share show", () -> shareShow(a, s))
                .row(R.drawable.ic_block, "Block on this phone", () -> block(a, s, changed))
                .show();
    }

    /** "More from this host", when there is more. */
    static void host(final Activity a, Sheet m, final Show s) {
        if (Rows.host(s).isEmpty() || new Store(a).byHost(s.foldedAuthor()).size() < 2) return;
        m.row(R.drawable.ic_format_list_bulleted, "More from " + s.author, () -> ShowListActivity.open(a, ShowListActivity.HOST + s.foldedAuthor() + "|" + s.author));
    }

    static void block(final Activity a, final Show s, final Runnable changed) {
        Ui.withPin(a, () -> Ui.confirm(a, "Block this show?", "\u201c" + s.name() + "\u201d will no longer be allowed on this phone.", "Block", () -> {
            Store store = new Store(a);
            store.remove(s.feedUrl);
            Feeds.takeBack(a);
            BrowseService.changed();
            PlayerService ps = PlayerService.get();
            if (ps != null && ps.show() != null && !store.isAllowed(ps.show().feedUrl)) ps.stopPlayback();
            changed.run();
        }));
    }
}
