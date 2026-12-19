package app.kosherpods;

import org.json.JSONException;
import org.json.JSONObject;

/** A podcast the user has approved. */
public class Show {
    public String feedUrl;
    public String title;
    public String author;
    public String imageUrl;
    /** On Raf's pre-vetted 24six list (vs. the scored Orthodox list). */
    public boolean prevetted;

    public Show(String feedUrl, String title, String author, String imageUrl) {
        this.feedUrl = feedUrl;
        this.title = title == null ? "" : title;
        this.author = author == null ? "" : author;
        this.imageUrl = imageUrl == null ? "" : imageUrl;
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("url", feedUrl);
        o.put("title", title);
        o.put("author", author);
        o.put("image", imageUrl);
        if (prevetted) o.put("prevetted", true);
        return o;
    }

    static Show fromJson(JSONObject o) {
        Show s = new Show(o.optString("url"), o.optString("title"), o.optString("author"), o.optString("image"));
        s.prevetted = o.optBoolean("prevetted", false);
        return s;
    }
}
