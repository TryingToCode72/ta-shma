package app.kosherpods;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** The Browse tiles. Ids match scripts/enrich.py, which tags each show in the shared list. */
final class Topics {
    static final class Topic {
        final String id, name;
        final int color;
        final Pattern title;   // used for shows the list hasn't tagged (e.g. approved on this phone)

        Topic(String id, String name, int color, String title) {
            this.id = id;
            this.name = name;
            this.color = color;
            this.title = Pattern.compile(title, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        }
    }

    static final int POPULAR = 0xFFB0304F;
    static final List<Topic> ALL = new ArrayList<>();

    static {
        add("daf", "Daf Yomi & Gemara", 0xFF1F5FA8, "\\bdaf\\b|gemara|talmud|masechta|masechet|דף|גמרא|מסכת");
        add("parsha", "Parsha", 0xFFB4502B, "pars?h|torah portion|chumash|פרש|חומש");
        add("halacha", "Halacha", 0xFF2B7A5B, "halach|halakh|shulchan|kitzur|הלכ|שולחן");
        add("mussar", "Mussar & Emunah", 0xFF7A4BA8, "mussar|emunah|bitachon|chizuk|inspir|mesillas|shmuz|hashkaf|אמונ|מוסר");
        add("chassidus", "Chassidus", 0xFF9A3560, "tanya|chass?id|sich[ao]|likk?utei|breslov|maamar|חסיד|תניא|ליקוטי");
        add("interviews", "Interviews", 0xFFA8641A, "interview|conversation|schmooz");
        add("history", "Jewish History", 0xFF5A4FB0, "histor|היסטורי");
        add("tanach", "Tanach", 0xFF39719B, "tanach|tanakh|navi\\b|neviim|tehillim|psalms|mishlei|megill|תנ.?ך|נביא|תהל");
        add("mishna", "Mishna & Rambam", 0xFF4D6B2F, "mishna|rambam|maimonid|משנה|רמב");
        add("yomtov", "Shabbos & Yom Tov", 0xFF3F4FA3, "shabb[oa]s|shabbat|holiday|yom tov|chanukah|purim|pesach|elul|sukk|שבת");
        add("tefillah", "Tefillah", 0xFF25767A, "tefil|prayer|daven|siddur|תפיל");
        add("family", "Family & Chinuch", 0xFFB23F4E, "parent|chinuch|marriage|shalom bayis|family|חינוך");
        add("kids", "For Kids", 0xFF1E7FA6, "\\bkids?\\b|children|bedtime|ילד");
        add("business", "Business", 0xFF3B6470, "business|money|entrepreneur|parnas");
        add("news", "News", 0xFF8A3A3A, "\\bnews\\b|headlines|חדשות");
        add("hebrew", "עברית", 0xFF4A5568, "^[^a-z]*[א-ת][^a-z]*$");
    }

    private static void add(String id, String name, int color, String re) { ALL.add(new Topic(id, name, color, re)); }

    /** Narrower choices inside a topic, by what the show is called. */
    private static final String[][] WITHIN = {
            {"daf", "Daf Yomi", "\\bdaf\\b|\u05d3\u05e3"}, {"daf", "Amud Yomi", "\\bamud"}, {"daf", "Yerushalmi", "yerushalmi"}, {"daf", "In depth", "iyun|depth|chabur|lomdus"},
            {"halacha", "Mishna Berura", "berura"}, {"halacha", "Kitzur", "kitzur"}, {"halacha", "Shabbos", "shabb"}, {"halacha", "Kashrus", "kashr|kosher"}, {"halacha", "Business", "business|choshen|money"},
            {"parsha", "Chassidus", "chass?id|sfas|likk?ut|sich|noam|kedushas"}, {"parsha", "Rashi", "rashi"}, {"parsha", "Ramban", "ramban"}, {"parsha", "Kids", "\\bkids?\\b|child"},
            {"mussar", "Mesillas Yesharim", "mesil|yesharim"}, {"mussar", "Bitachon", "bitac?h?on|bitochon"}, {"mussar", "Emunah", "emun"}, {"mussar", "Chovos Halevavos", "chov"},
            {"chassidus", "Tanya", "tanya|\u05ea\u05e0\u05d9\u05d0"}, {"chassidus", "Breslov", "breslo?e?v|nachman|moharan"}, {"chassidus", "Sichos", "sicha|sichos"}, {"chassidus", "Maamarim", "maamar|ma'amar"},
            {"mishna", "Rambam", "rambam|maimon|\u05e8\u05de\u05d1"}, {"mishna", "Mishna Yomis", "yomi"}, {"mishna", "Pirkei Avos", "avos|avot|ethics"},
            {"tanach", "Nach Yomi", "\\bnach\\b"}, {"tanach", "Tehillim", "teh?ill?im|psalm"}, {"tanach", "Navi", "navi|neviim|prophet"},
            {"yomtov", "Shabbos", "shabb"}, {"yomtov", "Pesach", "pesach|hagg?ad"}, {"yomtov", "Purim", "purim|megil"}, {"yomtov", "Chanukah", "chanuk"}, {"yomtov", "Elul", "elul|teshuv|rosh hash|kippur"},
            {"*", "Daily", "daily|\\byomi|hayom|every day"}, {"*", "Short", "minute|\\bmins?\\b|quick|short|brief"}, {"*", "\u05e2\u05d1\u05e8\u05d9\u05ea", "[\u05d0-\u05ea]"},
    };

    /** The ones that leave a fair choice of these shows, as name and pattern. */
    static List<Object[]> within(String id, List<Show> in) {
        List<Object[]> out = new ArrayList<>();
        for (String[] w : WITHIN) {
            if (!w[0].equals(id) && !w[0].equals("*") || id.equals("hebrew") && w[1].equals("\u05e2\u05d1\u05e8\u05d9\u05ea")) continue;
            Pattern p = Pattern.compile(w[2], Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            int n = 0;
            for (Show s : in) if (p.matcher(s.title).find()) n++;
            if (n >= 3 && n < in.size() * 9 / 10) out.add(new Object[]{w[1], p});
        }
        return out;
    }

    static Topic byId(String id) {
        for (Topic t : ALL) if (t.id.equals(id)) return t;
        return null;
    }

    /** Best guess from the title, for shows without tags. */
    static List<String> guess(String title) {
        List<String> out = new ArrayList<>();
        for (Topic t : ALL) if (t.title.matcher(title).find()) out.add(t.id);
        return out;
    }
}
