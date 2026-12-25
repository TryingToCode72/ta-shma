package app.kosherpods;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Finds allowed shows, forgiving the many ways Hebrew words are spelled in English. */
final class Search {
    private static final Pattern MARKS = Pattern.compile("[\\u0591-\\u05C7\\u0300-\\u036f'\\u2019\"\u05F3\u05F4]"),
            OTHER = Pattern.compile("[^a-z0-9\u05d0-\u05ea]+"), DOUBLE = Pattern.compile("([a-z])\\1+"),
            FINAL_T = Pattern.compile("([aeiou])t\\b"), FINAL_OS = Pattern.compile("[ou]s\\b"),
            FINAL_AH = Pattern.compile("ah\\b"), FINAL_EY = Pattern.compile("[ei]y\\b");

    /** Lower-case, no punctuation, and one spelling for shabbos/shabbat, chanukah/hanuka, halacha/halakha... */
    static String fold(String s) {
        StringBuilder out = new StringBuilder();
        for (String w : letters(s).split(" ")) { String c = SAME.get(w); out.append(out.length() == 0 ? "" : " ").append(c == null ? w : c); }
        return out.toString();
    }

    /** The spelling rules alone. */
    private static String letters(String s) {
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

    /** Words whose spellings differ too much for the rules above, already folded. First in each line is the one kept. */
    private static final java.util.Map<String, String> SAME = new java.util.HashMap<>();
    /** The same word in the other alphabet. */
    private static final java.util.Map<String, String> OTHER_WAY = new java.util.HashMap<>();

    static {
        // one word a line: the Hebrew first where there is one, then the usual English spelling, then the others
        for (String line : new String[]{
                "גמרא|gemara gemora gmara gemoro gemorah",
                "masechta mesechta maseches mesechtos masechtos masekhet masechet maseket mesechet",
                "פרשה פרשת|parsha parasha parshas parashas parshat parashat parshiyos parshiyot parshah",
                "תהילים תהלים|tehillim thilim tehilim tilim",
                "משנה משניות|mishna mishnah mishnayos mishnayot mishnas",
                "הלכה הלכות|halacha halachos halachot halocho halochos halakha halakhot",
                "שבת|shabbos shabbat shabbes shabas",
                "חנוכה|chanukah hanukkah chanuka hanukah",
                "יצחק|yitzchak yitzchok isaac yitzhak",
                "יעקב|yaakov yakov jacob yankov",
                "משה|moshe moishe",
                "תורה|torah toras torat",
                "תפילה|tefillah tefilla tefila tfila tefillos davening",
                "חסידות|chassidus chasidus chassidut hasidut chasidut chassidish",
                "מוסר|mussar musar",
                "אמונה|emunah emuna",
                "breslov breslev bratslav",
                "lubavitch lubavich",
                "שיעור|shiur shiurim",
                "הרב|rabbi rav rabi reb r",
                "דף|daf",
                "תניא|tanya",
                "פורים|purim",
                "פסח|pesach passover",
                "סוכות|sukkos succos sukkot succot",
                "סוכה|sukkah succah sukka succa",
                "שבועות|shavuos shavuot shevuos shevuot",
                "יומטוב|yomtov",
                "ברכות|brachos berachos brachot berachot berakhot berakhos",
                "עירובין|eruvin eiruvin",
                "פסחים|pesachim psachim",
                "שקלים|shekalim shkalim",
                "יומא|yoma",
                "ביצה|beitza beitzah beitsa betza",
                "ראש|rosh",
                "תענית|taanis taanit",
                "מגילה|megillah megilla megila",
                "מועד|moed moeid",
                "חגיגה|chagigah chagiga",
                "יבמות|yevamos yevamot",
                "כתובות|kesubos ketubot kesuvos ketubos kesubot",
                "נדרים|nedarim",
                "נזיר|nazir",
                "סוטה|sotah sota",
                "גיטין|gittin gitin",
                "קידושין|kiddushin kidushin",
                "בבא|bava baba",
                "קמא|kamma kama",
                "מציעא|metzia metziah",
                "בתרא|basra batra bathra",
                "סנהדרין|sanhedrin",
                "מכות|makkos makkot makos makot",
                "עבודה|avodah avoda",
                "זרה|zarah zara",
                "הוריות|horayos horayot",
                "זבחים|zevachim",
                "מנחות|menachos menachot",
                "חולין|chullin chulin hullin",
                "בכורות|bechoros bechorot",
                "ערכין|arachin erchin arakhin",
                "תמורה|temurah temura",
                "כריתות|kerisus kerisos keritot krisus",
                "מעילה|meilah meila",
                "תמיד|tamid",
                "נדה|niddah nidah nida",
                "בראשית|bereishis bereshit bereishit breishis breishit",
                "נח|noach",
                "לך|lech",
                "וירא|vayeira vayera",
                "חיי|chayei chaye",
                "שרה|sarah sara",
                "תולדות|toldos toldot",
                "ויצא|vayeitzei vayetze vayetzei",
                "וישלח|vayishlach",
                "וישב|vayeishev vayeshev",
                "מקץ|mikeitz miketz",
                "ויגש|vayigash",
                "ויחי|vayechi vayehi",
                "שמות|shemos shemot shmos shmot",
                "וארא|vaera vaeira",
                "בא|bo",
                "בשלח|beshalach",
                "יתרו|yisro yitro",
                "משפטים|mishpatim",
                "תרומה|terumah teruma",
                "תצוה|tetzaveh tetzave",
                "תשא|sisa tisa",
                "ויקהל|vayakhel",
                "פקודי|pekudei",
                "ויקרא|vayikra",
                "צו|tzav",
                "שמיני|shemini shmini",
                "תזריע|tazria",
                "מצורע|metzora",
                "אחרי|acharei achrei",
                "קדושים|kedoshim",
                "אמור|emor",
                "בהר|behar",
                "בחוקותי|bechukosai bechukotai",
                "במדבר|bamidbar bemidbar",
                "נשא|naso nasso",
                "בהעלותך|behaaloscha behaalotecha behaalosecha behaalotcha",
                "שלח|shelach shlach",
                "קרח|korach",
                "חקת|chukas chukat",
                "בלק|balak",
                "פנחס|pinchas",
                "מטות|matos matot mattos",
                "מסעי|masei massei",
                "דברים|devarim",
                "ואתחנן|vaeschanan vaetchanan",
                "עקב|eikev ekev",
                "ראה|reeh",
                "שופטים|shoftim",
                "תצא|seitzei teitzei tetze seitze",
                "תבוא|savo tavo",
                "נצבים|nitzavim",
                "וילך|vayeilech vayelech",
                "האזינו|haazinu",
        }) {
            String[] part = line.split("\\|"), w = part[part.length - 1].split(" ");
            String keep = letters(w[0]);
            for (int i = 1; i < w.length; i++) SAME.put(letters(w[i]), keep);
            if (part.length > 1) for (String he : part[0].split(" ")) {
                if (!OTHER_WAY.containsKey(keep)) OTHER_WAY.put(keep, he);
                OTHER_WAY.put(he, keep);
            }
        }
    }

    private static int find(String text, String word) {
        int at = text.indexOf(word);
        if (Character.isDigit(word.charAt(0)))                      // daf 2 isn't daf 12 or 23
            while (at >= 0 && (at > 0 && Character.isDigit(text.charAt(at - 1)) || at + word.length() < text.length() && Character.isDigit(text.charAt(at + word.length())))) at = text.indexOf(word, at + 1);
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
            if (all(e.folded(), words)) { out.add(e); if (out.size() >= max) break; }
        }
        return out;
    }

    /** Are all these folded words in it? */
    static boolean all(String folded, String[] words) {
        for (String w : words) if (find(folded, w) < 0) return false;
        return true;
    }

    /** Every word of the phrase as a word of its own, in either alphabet: Bo, but not book. */
    static boolean whole(String folded, String phrase) { return whole(folded, fold(phrase).split(" ")); }

    static boolean whole(String folded, String[] words) {
        String t = " " + folded + " ";
        for (String w : words) {
            String other = OTHER_WAY.get(w);
            if (!t.contains(" " + w + " ") && (other == null || !t.contains(" " + other + " "))) return false;
        }
        return true;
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
