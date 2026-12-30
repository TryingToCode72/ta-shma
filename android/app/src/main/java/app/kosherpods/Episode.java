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
    /** Web page and chapter file, when the feed gives them. */
    String link = "", chaptersUrl = "";
    /** The feed's own id for it, which outlives a change of address. */
    String guid = "";
    /** Came from a backup file, so its audio is checked against the feed when it plays. */
    boolean restored;
    /** From the feed; 0 when it gives none. */
    int season, number;
    /** When it was last played (history only). */
    long heardAt;
    /** Comes after one just finished, in a show that goes in order. */
    transient boolean next;
    /** Downloaded by itself, so it may be tidied away by itself too. */
    boolean auto;
    /** The notes were shortened to save space; Notes.full() finds the rest. */
    boolean cut;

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
            if (!link.isEmpty()) o.put("l", link);
            if (!chaptersUrl.isEmpty()) o.put("c", chaptersUrl);
            if (restored) o.put("r", true);
            if (auto) o.put("au", true);
            if (heardAt > 0) o.put("h", heardAt);
            if (cut || description.length() > 4000) o.put("x", true);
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
        e.link = o.optString("l");
        e.chaptersUrl = o.optString("c");
        e.heardAt = o.optLong("h");
        e.restored = o.optBoolean("r");
        e.auto = o.optBoolean("au");
        e.cut = o.optBoolean("x") || e.description.length() == 400;      // 5.0 previews had no mark
        return e;
    }

    /** The episode's own artwork, or the show's. */
    String art() { return !imageUrl.isEmpty() ? imageUrl : showImage; }

    /** Copy without the long show notes, for lists that can grow. */
    Episode brief() {
        Episode e = fromJson(toJson());
        if (e.description.length() > 400) { e.description = e.description.substring(0, 400); e.cut = true; }
        return e;
    }

    /** Short plain-text summary for list rows (cached: HTML parsing is slow). */
    private String blurb;
    String blurb() {
        if (blurb == null) {
            String d = description.length() > 700 ? description.substring(0, 700) : description;
            blurb = d.replaceAll("(?s)<(style|script).*?</\\1>", " ").replaceAll("(?i)</?(i|em|b|strong|a|span|u|font)\\b[^>]*>", "").replaceAll("<[^>]*>?", " ").replace("&nbsp;", " ").replace("&amp;", "&")
                    .replace("&#39;", "'").replace("&rsquo;", "\u2019").replace("&quot;", "\"").replaceAll("&[a-z#0-9]+;", " ").replaceAll("\\s+", " ").replaceAll(" ([,.;:!?])", "$1").trim();
        }
        return blurb;
    }

    private String folded;
    /** Title normalised for search. */
    String folded() { if (folded == null) folded = Search.fold(title); return folded; }
    void folded(String ready) { folded = ready; }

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
