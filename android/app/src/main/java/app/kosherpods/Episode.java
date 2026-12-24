package app.kosherpods;

import org.json.JSONException;
import org.json.JSONObject;

/** One episode parsed from an allowlisted feed. */
public class Episode {
    public String title = "";
    public String audioUrl = "";
    public String description = "";
    public String pubDate = "";
    public long pubMillis = 0;
    public String duration = "";
    public String imageUrl = "";
    /** Which show it belongs to (filled in when it leaves the show screen: queue, downloads). */
    public String feedUrl = "";
    public String showTitle = "";
    public String showImage = "";

    Episode withShow(Show s) {
        feedUrl = s.feedUrl;
        showTitle = s.title;
        showImage = s.imageUrl;
        return this;
    }

    JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("t", title).put("a", audioUrl).put("d", description.length() > 4000 ? description.substring(0, 4000) : description)
                    .put("pm", pubMillis).put("du", duration).put("i", imageUrl)
                    .put("f", feedUrl).put("st", showTitle).put("si", showImage);
        } catch (JSONException ignored) {
        }
        return o;
    }

    static Episode fromJson(JSONObject o) {
        Episode e = new Episode();
        e.title = o.optString("t");
        e.audioUrl = o.optString("a");
        e.description = o.optString("d");
        e.pubMillis = o.optLong("pm");
        e.duration = o.optString("du");
        e.imageUrl = o.optString("i");
        e.feedUrl = o.optString("f");
        e.showTitle = o.optString("st");
        e.showImage = o.optString("si");
        return e;
    }

    /** The episode's own artwork, or the show's. */
    String art() { return !imageUrl.isEmpty() ? imageUrl : showImage; }

    /** Copy without the long show notes, for lists that can grow. */
    Episode brief() {
        Episode e = fromJson(toJson());
        if (e.description.length() > 400) e.description = e.description.substring(0, 400);
        return e;
    }

    /** Short plain-text summary for list rows (cached: HTML parsing is slow). */
    private String blurb;
    String blurb() {
        if (blurb == null) {
            String d = description.length() > 700 ? description.substring(0, 700) : description;
            blurb = d.replaceAll("(?s)<(style|script).*?</\\1>", " ").replaceAll("<[^>]*>?", " ").replace("&nbsp;", " ").replace("&amp;", "&")
                    .replace("&#39;", "'").replace("&rsquo;", "\u2019").replace("&quot;", "\"").replaceAll("&[a-z#0-9]+;", " ").replaceAll("\\s+", " ").trim();
        }
        return blurb;
    }

    Show show() { return new Show(feedUrl, showTitle, "", showImage); }

    /** "1:02:03" or "12:34" to milliseconds, 0 if unknown. */
    long durationMs() {
        if (duration == null || duration.isEmpty()) return 0;
        try {
            long t = 0;
            for (String p : duration.split(":")) t = t * 60 + Long.parseLong(p.trim());
            return t * 1000;
        } catch (Exception ex) {
            return 0;
        }
    }
}
