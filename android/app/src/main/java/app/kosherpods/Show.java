package app.kosherpods;

import org.json.JSONException;
import org.json.JSONObject;

/** A podcast the user has approved. */
public class Show {
    public String feedUrl;
    public String title;
    public String author;
    public String imageUrl;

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
        return o;
    }

    static Show fromJson(JSONObject o) {
        return new Show(o.optString("url"), o.optString("title"), o.optString("author"), o.optString("image"));
    }
}
