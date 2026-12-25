package app.kosherpods;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Finds allowed shows, forgiving the many ways Hebrew words are spelled in English. */
final class Search {
    /** Lower-case, no punctuation, and one spelling for shabbos/shabbat, chanukah/hanuka, halacha/halakha... */
    static String fold(String s) {
        String t = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKD).toLowerCase(Locale.ROOT);
        t = MARKS.matcher(t).replaceAll("");
        t = OTHER.matcher(t).replaceAll(" ").trim();
        t = t.replace("tz", "z").replace("ts", "z").replace("kh", "h").replace("ch", "h").replace("ph", "f").replace("th", "s");
        t = DOUBLE.matcher(t).replaceAll("$1");              // tt, bb, ss
        t = FINAL_T.matcher(t).replaceAll("$1s");            // shabbat / shabbos, brachot / brachos
        t = FINAL_OS.matcher(t).replaceAll("as");
        t = FINAL_AH.matcher(t).replaceAll("a");
        return FINAL_EY.matcher(t).replaceAll("i");
    }

    private static final Pattern MARKS = Pattern.compile("[\\u0591-\\u05C7\\u0300-\\u036f'\\u2019\"\u05F3\u05F4]"),
            OTHER = Pattern.compile("[^a-z0-9\u05d0-\u05ea]+"), DOUBLE = Pattern.compile("([a-z])\\1+"),
            FINAL_T = Pattern.compile("([aeiou])t\\b"), FINAL_OS = Pattern.compile("[ou]s\\b"),
            FINAL_AH = Pattern.compile("ah\\b"), FINAL_EY = Pattern.compile("[ei]y\\b");

    static List<Show> shows(List<Show> all, String query) {
        String q = fold(query);
        final List<Object[]> hits = new ArrayList<>();
        if (q.isEmpty()) return new ArrayList<>();
        String[] words = q.split(" ");
        for (Show s : all) {
            String f = s.folded();
            int score = 0;
            boolean ok = true;
            for (String w : words) {
                int at = f.indexOf(w);
                if (at < 0) { ok = false; break; }
                score += at == 0 ? 6 : f.charAt(at - 1) == ' ' ? 4 : 1;
            }
            if (!ok) continue;
            String title = fold(s.title);
            if (title.startsWith(q)) score += 10;
            else if (title.contains(q)) score += 5;
            if (s.rank < 200) score += 4 - s.rank / 50;
            hits.add(new Object[]{s, score});
        }
        Collections.sort(hits, (a, b) -> (Integer) b[1] - (Integer) a[1]);
        List<Show> out = new ArrayList<>();
        for (Object[] h : hits) out.add((Show) h[0]);
        return out;
    }

    static List<Episode> episodes(List<Episode> all, String query, int max) {
        String q = fold(query);
        String[] words = q.split(" ");
        List<Episode> out = new ArrayList<>();
        if (q.length() < 2) return out;
        for (Episode e : all) {
            String f = e.folded();
            boolean ok = true;
            for (String w : words) if (!f.contains(w)) { ok = false; break; }
            if (ok) { out.add(e); if (out.size() >= max) break; }
        }
        return out;
    }
}
