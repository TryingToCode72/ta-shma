package app.kosherpods;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** A podcast the user has approved. */
public class Show {
    public String feedUrl;
    public String title;
    public String author;
    public String imageUrl;
    /** On Raf's pre-vetted 24six list (vs. the scored Orthodox list). */
    public boolean prevetted;
    /** One line about the show, from the shared list. */
    public String about = "";
    /** Place in the top list (1 = first), or a large number. */
    public int rank = 9999;
    List<String> topics = new ArrayList<>();
    private String key, folded, foldedTitle, foldedAuthor, fileName;

    public Show(String feedUrl, String title, String author, String imageUrl) {
        this.feedUrl = feedUrl;
        this.title = title == null ? "" : title;
        this.author = author == null ? "" : author;
        this.imageUrl = imageUrl == null ? "" : imageUrl;
    }

    String key() {
        if (key == null) key = Store.key(feedUrl);
        return key;
    }

    String name() { return title.isEmpty() ? feedUrl : title.replace(" -- ", " \u2013 "); }

    /** Title and host, normalised for search. */
    String folded() {
        if (folded == null) folded = Search.fold(title + " " + author);
        return folded;
    }

    String foldedTitle() { if (foldedTitle == null) foldedTitle = Search.fold(title); return foldedTitle; }

    String foldedAuthor() { if (foldedAuthor == null) foldedAuthor = Search.fold(author); return foldedAuthor; }

    /** Name of its file in the search index. */
    String fileName() { if (fileName == null) fileName = Net.sha(key()); return fileName; }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("url", feedUrl);
        o.put("title", title);
        o.put("author", author);
        o.put("image", imageUrl);
        if (!about.isEmpty()) o.put("about", about);
        if (prevetted) o.put("prevetted", true);
        return o;
    }

    static Show fromJson(JSONObject o) {
        Show s = new Show(o.optString("url", o.optString("feedUrl")), o.optString("title"), o.optString("author"), o.optString("image"));
        s.prevetted = o.optBoolean("prevetted", o.optString("source").startsWith("24six"));
        s.about = o.optString("about");
        s.rank = o.optInt("rank", 9999);
        JSONArray t = o.optJSONArray("topics");
        if (t != null) for (int i = 0; i < t.length(); i++) s.topics.add(t.optString(i));
        else s.topics.addAll(Topics.guess(s.title));
        return s;
    }
}
