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
        t = FINAL_EY.matcher(t).replaceAll("i");
        StringBuilder out = new StringBuilder();
        for (String w : t.split(" ")) { String c = SAME.get(w); out.append(out.length() == 0 ? "" : " ").append(c == null ? w : c); }
        return out.toString();
    }

    /** Words whose spellings differ too much for the rules above, already folded. First in each line is the one kept. */
    private static final java.util.Map<String, String> SAME = new java.util.HashMap<>();
    /** The same word in the other alphabet. */
    private static final java.util.Map<String, String> OTHER_WAY = new java.util.HashMap<>();

    static {
        for (String line : new String[]{
                "gemara gemora gmara gemoro", "masehta mesehta masehes mesehes maseheta masehas mesehas mesihta masehtos mesehtas masehtas", "parsha parasha parshas parashas parsa parshiyas parshiyos parashat parshat parashiyas",
                "tehilim silim tehilem thilim tilim", "mishna mishnayas mishnayos misna mishnah mishnas", "halaha halahas halaho halohas haloho", "shabas shabos shabes shabat sabas",
                "hanuka hanuko hanukah hanaka hanukka", "yizhak yizhok izhak isaac", "yakov jacob yankov yakof", "moshe moishe moshi", "tora toras toiro toro", "tefila tfila tefilas davening davenen",
                "hasidas hasidus hasidut hasidish hasidic", "musar muser", "emuna emuno", "breslov breslev bratslav brazlav", "lubavih lubavith", "shiur sheur shiurim shiurem", "rabi rav rabbi reb r",
                "daf dof", "humash humosh", "yomtav yomtov", "pesah pesoh pasover", "sukas sukos sukah suka", "shavuas shavuos shevuas"}) {
            String[] w = line.split(" ");
            for (int i = 1; i < w.length; i++) SAME.put(w[i], w[0]);
        }
        String[] he = {"gemara", "\u05d2\u05de\u05e8\u05d0", "parsha", "\u05e4\u05e8\u05e9\u05d4", "halaha", "\u05d4\u05dc\u05db\u05d4", "tehilim", "\u05ea\u05d4\u05d9\u05dc\u05d9\u05dd", "mishna", "\u05de\u05e9\u05e0\u05d4", "daf", "\u05d3\u05e3",
                "shabas", "\u05e9\u05d1\u05ea", "tora", "\u05ea\u05d5\u05e8\u05d4", "tefila", "\u05ea\u05e4\u05d9\u05dc\u05d4", "hasidas", "\u05d7\u05e1\u05d9\u05d3\u05d5\u05ea", "musar", "\u05de\u05d5\u05e1\u05e8", "emuna", "\u05d0\u05de\u05d5\u05e0\u05d4",
                "tanya", "\u05ea\u05e0\u05d9\u05d0", "rabi", "\u05d4\u05e8\u05d1", "shiur", "\u05e9\u05d9\u05e2\u05d5\u05e8", "hanuka", "\u05d7\u05e0\u05d5\u05db\u05d4", "pesah", "\u05e4\u05e1\u05d7", "purim", "\u05e4\u05d5\u05e8\u05d9\u05dd"};
        for (int i = 0; i < he.length; i += 2) { OTHER_WAY.put(he[i], he[i + 1]); OTHER_WAY.put(he[i + 1], he[i]); }
    }

    private static int find(String text, String word) {
        int at = text.indexOf(word);
        if (at >= 0) return at;
        String other = OTHER_WAY.get(word);
        return other == null ? -1 : text.indexOf(other);
    }

    /** At most one letter wrong, added, missing or swapped, anywhere at the start of a word. */
    static boolean close(String word, String typed) {
        int n = typed.length();
        for (int len = n - 1; len <= n + 1; len++) if (len <= word.length() && len > 2 && oneOff(word.substring(0, len), typed)) return true;
        return false;
    }

    private static boolean oneOff(String a, String b) {
        int i = 0, x = a.length(), y = b.length();
        while (i < x && i < y && a.charAt(i) == b.charAt(i)) i++;
        while (x > i && y > i && a.charAt(x - 1) == b.charAt(y - 1)) { x--; y--; }
        if (x - i <= 1 && y - i <= 1) return true;
        return x - i == 2 && y - i == 2 && a.charAt(i) == b.charAt(i + 1) && a.charAt(i + 1) == b.charAt(i);
    }

    private static final Pattern MARKS = Pattern.compile("[\\u0591-\\u05C7\\u0300-\\u036f'\\u2019\"\u05F3\u05F4]"),
            OTHER = Pattern.compile("[^a-z0-9\u05d0-\u05ea]+"), DOUBLE = Pattern.compile("([a-z])\\1+"),
            FINAL_T = Pattern.compile("([aeiou])t\\b"), FINAL_OS = Pattern.compile("[ou]s\\b"),
            FINAL_AH = Pattern.compile("ah\\b"), FINAL_EY = Pattern.compile("[ei]y\\b");

    static List<Show> shows(List<Show> all, String query) {
        String q = query.trim().length() < 2 ? query.trim().toLowerCase(Locale.ROOT) : fold(query);          // "r" is only a beginning, not yet a rabbi
        final List<Object[]> hits = new ArrayList<>();
        if (q.isEmpty()) return new ArrayList<>();
        String[] words = q.split(" ");
        for (Show s : all) {
            String f = s.folded();
            int score = 0;
            boolean ok = true;
            for (String w : words) {
                int at = find(f, w);
                if (at < 0) { ok = false; break; }
                score += at == 0 ? 6 : f.charAt(at - 1) == ' ' ? 4 : 1;
            }
            if (!ok) continue;
            String title = s.foldedTitle();
            if (title.startsWith(q)) score += 10;
            else if (title.contains(q)) score += 5;
            if (s.rank < 200) score += 4 - s.rank / 50;
            hits.add(new Object[]{s, score});
        }
        Collections.sort(hits, (a, b) -> (Integer) b[1] - (Integer) a[1]);
        List<Show> out = new ArrayList<>();
        for (Object[] h : hits) out.add((Show) h[0]);
        if (out.size() < 3 && q.length() >= 4) near(all, words, out);
        return out;
    }

    /** Few results: also take shows where a longer word is one letter off. */
    private static void near(List<Show> all, String[] words, List<Show> out) {
        java.util.Set<Show> have = new java.util.HashSet<>(out);
        for (Show s : all) {
            if (have.contains(s) || out.size() >= 30) continue;
            String f = s.folded();
            boolean ok = true;
            for (String w : words) {
                boolean hit = find(f, w) >= 0;
                if (!hit && w.length() >= 4) for (String x : f.split(" ")) if (close(x, w)) { hit = true; break; }
                if (!hit) { ok = false; break; }
            }
            if (ok) out.add(s);
        }
    }

    static List<Episode> episodes(List<Episode> all, String query, int max) {
        String q = fold(query);
        String[] words = q.split(" ");
        List<Episode> out = new ArrayList<>();
        if (q.length() < 2) return out;
        for (Episode e : all) {
            String f = e.folded();
            boolean ok = true;
            for (String w : words) if (find(f, w) < 0) { ok = false; break; }
            if (ok) { out.add(e); if (out.size() >= max) break; }
        }
        return out;
    }

    /** Episodes whose notes, rather than titles, have every word. Slow: not for the main thread. */
    static List<Episode> notes(List<Episode> all, String query, int max) {
        String[] words = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<Episode> out = new ArrayList<>();
        if (query.trim().length() < 3) return out;
        for (Episode e : all) {
            boolean ok = true;
            for (String w : words) if (!has(e.description, w)) { ok = false; break; }
            if (ok) { out.add(e); if (out.size() >= max) break; }
        }
        return out;
    }

    private static boolean has(String text, String w) {
        char lo = w.charAt(0), up = Character.toUpperCase(lo);
        for (int i = 0, n = text.length() - w.length(); i <= n; i++) {
            char c = text.charAt(i);
            if ((c == lo || c == up) && (i == 0 || !Character.isLetterOrDigit(text.charAt(i - 1))) && text.regionMatches(true, i, w, 0, w.length())) return true;
        }
        return false;
    }
}
