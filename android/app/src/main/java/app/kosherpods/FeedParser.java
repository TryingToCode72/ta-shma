package app.kosherpods;

import android.content.Context;
import android.text.Html;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Parses RSS 2.0 podcast feeds (with iTunes extensions). */
final class FeedParser {
    static final class Feed {
        String title = "";
        String author = "";
        String imageUrl = "";
        String description = "", link = "";
        final List<Episode> episodes = new ArrayList<>();
        boolean fromCache;
        boolean broken;          // ended in the middle of something unreadable
        boolean serial;          // meant to be heard in order
    }

    private static final String ITUNES = "http://www.itunes.com/dtds/podcast-1.0.dtd";

    /** Downloads and parses a feed; falls back to the last cached copy when offline. */
    static Feed load(Context c, String feedUrl) throws Exception {
        File cache = Net.cacheFile(c, "feeds", Store.normalize(feedUrl));
        try {
            android.content.SharedPreferences marks = c.getApplicationContext().getSharedPreferences("kosherpods_http", Context.MODE_PRIVATE);
            String k = Store.key(feedUrl);
            String[] m = cache.exists() ? new String[]{marks.getString("e:" + k, null), marks.getString("m:" + k, null)} : new String[2];
            byte[] data = Net.get(Store.normalize(feedUrl), m);
            if (data == null) {                              // nothing new since last time
                byte[] old = Net.readFile(cache);
                if (old != null) return parse(old);
                data = Net.get(Store.normalize(feedUrl));
                m = new String[2];
            }
            Feed f = parse(data);
            if (f.broken) {                                  // what was saved before may hold more
                byte[] old = Net.readFile(cache);
                Feed was = old == null ? null : parse(old);
                if (was != null && was.episodes.size() > f.episodes.size()) { was.fromCache = true; return was; }
            }
            if (Net.writeFile(cache, data)) marks.edit().putString("e:" + k, m[0]).putString("m:" + k, m[1]).apply();
            EpisodeIndex.write(c, feedUrl, f.episodes);
            return f;
        } catch (Exception e) {
            byte[] old = Net.readFile(cache);
            if (old == null) throw e;
            Feed f = parse(old);
            f.fromCache = true;
            return f;
        }
    }

    /** The last saved copy, or null. */
    static Feed cached(Context c, String feedUrl) throws Exception {
        byte[] old = Net.readFile(Net.cacheFile(c, "feeds", Store.normalize(feedUrl)));
        return old == null ? null : parse(old);
    }

    static Feed parse(byte[] data) throws Exception {
        XmlPullParser p = Xml.newPullParser();
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        try { p.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true); } catch (Exception ignored) { }       // a stray & is no reason to give up
        p.setInput(new ByteArrayInputStream(data), null);
        Feed feed = new Feed();
        Episode ep = null;
        boolean inImage = false;
        boolean sawRss = false;
        int ev = p.getEventType();
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                String name = p.getName();
                String ns = p.getNamespace();
                if ("rss".equals(name) || "channel".equals(name)) sawRss = true;
                if ("item".equals(name)) {
                    ep = new Episode();
                } else if ("image".equals(name) && ITUNES.equals(ns)) {
                    String href = p.getAttributeValue(null, "href");
                    if (href != null) {
                        if (ep != null) ep.imageUrl = href.trim();
                        else feed.imageUrl = href.trim();
                    }
                } else if ("image".equals(name) && ep == null && (ns == null || ns.isEmpty())) {
                    inImage = true;
                } else if ("chapters".equals(name) && ep != null) {
                    String url = p.getAttributeValue(null, "url");
                    if (url != null) ep.chaptersUrl = url.trim();
                } else if ("enclosure".equals(name) && ep != null) {
                    String url = p.getAttributeValue(null, "url");
                    if (url != null && ep.audioUrl.isEmpty()) ep.audioUrl = url.trim();
                } else if (ns == null || ns.isEmpty() || ITUNES.equals(ns)
                        || "http://purl.org/rss/1.0/modules/content/".equals(ns)) {
                    String text = null;
                    if ("title".equals(name) || "pubDate".equals(name) || "author".equals(name)
                            || "duration".equals(name) || "description".equals(name)
                            || "summary".equals(name) || "url".equals(name) || "encoded".equals(name) || "link".equals(name) || "season".equals(name) || "episode".equals(name) || "type".equals(name) || "guid".equals(name)) {
                        text = safeText(p);
                    }
                    if (text != null) {
                        text = text.trim();
                        if (ep != null) {
                            if ("title".equals(name) && (ns == null || ns.isEmpty())) ep.title = text;
                            else if ("link".equals(name) && text.startsWith("http")) ep.link = text;
                            else if ("guid".equals(name)) ep.guid = text;
                            else if ("season".equals(name)) ep.season = number(text);
                            else if ("episode".equals(name)) ep.number = number(text);
                            else if ("pubDate".equals(name)) { ep.pubDate = text; ep.pubMillis = parseDate(text); }
                            else if ("duration".equals(name)) ep.duration = formatDuration(text);
                            else if (("description".equals(name) || "summary".equals(name) || "encoded".equals(name))
                                    && text.length() > ep.description.length()) ep.description = text;
                        } else if (inImage) {
                            if ("url".equals(name) && feed.imageUrl.isEmpty()) feed.imageUrl = text;
                        } else {
                            if ("title".equals(name) && feed.title.isEmpty()) feed.title = text;
                            else if ("type".equals(name)) feed.serial = text.equalsIgnoreCase("serial");
                            else if ("link".equals(name) && text.startsWith("http") && feed.link.isEmpty()) feed.link = text;
                            else if ("author".equals(name) && ITUNES.equals(ns)) feed.author = text;
                            else if (("description".equals(name) || "summary".equals(name)) && feed.description.isEmpty())
                                feed.description = text;
                        }
                        ev = p.getEventType();
                        if (ev == XmlPullParser.END_TAG) continue; // safeText consumed text; handle end tag below
                    }
                }
            } else if (ev == XmlPullParser.END_TAG) {
                String name = p.getName();
                if ("item".equals(name) && ep != null) {
                    if (!ep.audioUrl.isEmpty()) feed.episodes.add(ep);
                    ep = null;
                } else if ("image".equals(name) && (p.getNamespace() == null || p.getNamespace().isEmpty())) {
                    inImage = false;
                }
            }
            try { ev = p.next(); } catch (Exception e) { if (feed.episodes.isEmpty()) throw e; feed.broken = true; break; }
        }
        if (!sawRss) throw new Exception("That link is not a podcast RSS feed");
        Collections.sort(feed.episodes, new Comparator<Episode>() {
            @Override public int compare(Episode a, Episode b) { return Long.compare(b.pubMillis, a.pubMillis); }
        });
        return feed;
    }

    private static int number(String s) { try { return Math.max(0, Integer.parseInt(s)); } catch (NumberFormatException e) { return 0; } }

    private static String safeText(XmlPullParser p) {
        try {
            return p.nextText();
        } catch (Exception e) {
            return null;
        }
    }

    private static final String[] DATE_FORMATS = {
        "EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, d MMM yyyy HH:mm:ss Z",
        "dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm Z", "yyyy-MM-dd'T'HH:mm:ssZ", "EEE, dd MMM yyyy",
    };

    static long parseDate(String s) {
        for (String f : DATE_FORMATS) {
            try {
                Date d = new SimpleDateFormat(f, Locale.US).parse(s);
                if (d != null) return d.getTime();
            } catch (Exception ignored) {
            }
        }
        return 0;
    }

    static String formatDuration(String raw) {
        try {
            int total;
            if (raw.contains(":")) {
                String[] parts = raw.split(":");
                total = 0;
                for (String part : parts) total = total * 60 + Integer.parseInt(part.trim().split("\\.")[0]);
            } else {
                total = Integer.parseInt(raw.split("\\.")[0]);
            }
            return Ui.time(total * 1000L);
        } catch (Exception e) {
            return raw;
        }
    }

    @SuppressWarnings("deprecation")
    static String plain(String html) {
        if (html == null) return "";
        return Html.fromHtml(html).toString().replaceAll("\\s+\n", "\n").replaceAll("\n{3,}", "\n\n").trim();
    }
}
