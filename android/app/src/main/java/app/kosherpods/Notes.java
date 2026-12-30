package app.kosherpods;

import android.app.Activity;
import android.text.Html;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Show notes. One view per paragraph, so the keypad can walk through them; OK on a paragraph jumps to its
 * time or offers its links. Links are never opened here, only shared: the app itself shows nothing unapproved.
 */
final class Notes {
    private static final Pattern TIME = Pattern.compile("(?<![\\d:])((?:\\d{1,2}:)?[0-5]?\\d:[0-5]\\d)(?![\\d:])");
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"]+[^\\s<>\".,;:!?)]");

    /** Blocking. The complete notes of an episode whose copy was shortened. */
    static Episode full(Activity a, Episode e) throws Exception {
        FeedParser.Feed f = FeedParser.cached(a, e.feedUrl);
        if (f != null) { boolean in = false; for (Episode x : f.episodes) if (x.audioUrl.equals(e.audioUrl)) in = true; if (!in) f = null; }      // newer than the copy here
        if (f == null) f = FeedParser.load(a, e.feedUrl);
        for (Episode x : f.episodes) if (x.audioUrl.equals(e.audioUrl)) {
            e.description = x.description;
            e.link = x.link;
            e.chaptersUrl = x.chaptersUrl;
            e.cut = false;
            break;
        }
        return e;
    }

    @SuppressWarnings("deprecation")
    static void fill(final Activity a, final LinearLayout box, final Episode e) {
        box.removeAllViews();
        Spanned all = Html.fromHtml(e.description.replaceAll("(?is)<(style|script).*?</\\1>", ""));
        // feeds without HTML keep their line breaks as plain newlines, which fromHtml drops
        if (!e.description.contains("<") && e.description.contains("\n")) all = new SpannableStringBuilder(e.description);
        String s = all.toString();
        boolean gap = false;
        for (int from = 0, n = 0; from <= s.length() && n < 300; ) {
            int to = s.indexOf('\n', from);
            if (to < 0) to = s.length();
            CharSequence line = trim(all.subSequence(from, to));
            from = to + 1;
            if (EpisodesActivity.tidy(line.toString()).isEmpty()) { gap = box.getChildCount() > 0; continue; }
            box.addView(paragraph(a, line, e), Ui.margins(a, Ui.matchWrap(), 0, !gap ? 0 : bullet(line) ? 2 : 8, 0, 0));
            gap = false;
            n++;
        }
    }

    private static boolean bullet(CharSequence l) { return l instanceof Spanned && ((Spanned) l).getSpans(0, l.length(), android.text.style.BulletSpan.class).length > 0; }

    private static CharSequence trim(CharSequence c) {
        int a = 0, b = c.length();
        while (a < b && blank(c.charAt(a))) a++;
        while (b > a && blank(c.charAt(b - 1))) b--;
        return c.subSequence(a, b);
    }

    private static boolean blank(char c) { return c <= ' ' || c == '\u00a0' || c == '\ufffc' || c == '\u200b'; }

    private static View paragraph(final Activity a, CharSequence line, final Episode e) {
        SpannableStringBuilder t = new SpannableStringBuilder(line);
        final Set<String> links = new LinkedHashSet<>();
        for (URLSpan u : t.getSpans(0, t.length(), URLSpan.class)) {
            final String url = u.getURL();
            int from = t.getSpanStart(u), to = t.getSpanEnd(u);
            t.removeSpan(u);
            if (!url.startsWith("http") && !url.startsWith("mailto:")) continue;
            links.add(url);
            t.setSpan(new Tap(() -> link(a, url), false), from, to, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        for (android.text.style.BulletSpan u : t.getSpans(0, t.length(), android.text.style.BulletSpan.class)) {
            int from = t.getSpanStart(u), to = t.getSpanEnd(u);
            t.removeSpan(u);
            t.setSpan(new android.text.style.BulletSpan(Ui.dp(a, 10), Ui.SUBTLE), from, to, Spannable.SPAN_INCLUSIVE_EXCLUSIVE);
        }
        Matcher m = URL.matcher(t);
        while (m.find()) if (t.getSpans(m.start(), m.end(), Tap.class).length == 0) {
            final String url = m.group();
            links.add(url);
            t.setSpan(new Tap(() -> link(a, url), false), m.start(), m.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        final List<Long> times = new ArrayList<>();
        m = TIME.matcher(t);
        while (m.find()) if (t.getSpans(m.start(), m.end(), Tap.class).length == 0) {
            long s = 0;
            for (String p : m.group(1).split(":")) s = s * 60 + Long.parseLong(p);
            final long ms = s * 1000;
            if (e.durationMs() > 0 && ms > e.durationMs()) continue;            // a time of day, not a place in the episode
            times.add(ms);
            t.setSpan(new Tap(() -> jump(a, e, ms), true), m.start(), m.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView v = Ui.text(a, "", 15, 0xFFD5D9E2, Ui.REGULAR);
        v.setText(t);
        v.setLineSpacing(0, 1.3f);
        v.setPadding(Ui.edge(a), Ui.dp(a, 4), Ui.edge(a), Ui.dp(a, 4));
        final Runnable ok = times.size() + links.size() > 1 ? () -> choose(a, e, times, links) : !times.isEmpty() ? () -> jump(a, e, times.get(0)) : links.isEmpty() ? null : () -> link(a, links.iterator().next());
        if (ok != null) Ui.tap(v, 8, x -> { if (android.os.SystemClock.uptimeMillis() - tapped > 400) ok.run(); });       // unless the tap already hit a word
        else { v.setFocusable(true); v.setForeground(Ui.focus(a, 8)); }
        if (times.size() + links.size() > 1) v.setMovementMethod(new SpanTouch());
        return v;
    }

    /** Taps on a coloured word go to that word; everything else is left to the paragraph. */
    private static final class SpanTouch extends android.text.method.LinkMovementMethod {
        @Override public boolean onKeyDown(TextView w, Spannable t, int code, android.view.KeyEvent e) { return false; }
        @Override public boolean canSelectArbitrarily() { return false; }
        @Override public void initialize(TextView w, Spannable t) { }
        @Override public void onTakeFocus(TextView w, Spannable t, int dir) { }
    }

    private static long tapped;

    private static final class Tap extends ClickableSpan {
        private final Runnable r;

        private final boolean time;          // amber plays; a link is only underlined

        Tap(Runnable r, boolean time) { this.r = r; this.time = time; }

        @Override public void onClick(View v) { tapped = android.os.SystemClock.uptimeMillis(); r.run(); }

        @Override public void updateDrawState(TextPaint p) { p.setColor(time ? Ui.ACCENT : Ui.TEXT); p.setUnderlineText(!time); }
    }

    private static void choose(Activity a, Episode e, List<Long> times, Set<String> links) {
        Sheet s = new Sheet(a).title("In this part of the notes");
        for (final long t : times) s.row(R.drawable.ic_play_arrow_fill, "Play from " + Ui.time(t), () -> jump(a, e, t));
        for (final String l : links) s.row(R.drawable.ic_share, l.replaceFirst("^(https?://(www\\.)?|mailto:)", ""), () -> Menus.share(a, "", l));
        s.show();
    }

    static void jump(Activity a, Episode e, long ms) {
        PlayerService s = PlayerService.get();
        if (Rows.isCurrent(e)) { s.seekTo((int) ms); s.keepGoing(); }
        else { new Store(a).setPosition(e.audioUrl, (int) ms); Rows.play(a, e); }
        Ui.toast(a, "Playing from " + Ui.time(ms));
    }

    private static void link(Activity a, String url) {
        new Sheet(a).title("Link in the notes").message(url)
                .row(R.drawable.ic_share, "Send this link", () -> Menus.share(a, "", url)).show();
    }
}
