package app.kosherpods;

import java.util.Calendar;

/** The Jewish calendar as far as listening goes: today's daf, this week's parsha and the Yom Tov coming up. */
final class Luach {
    // days are counted from 1 January 1970; Hebrew years start with Tishrei here
    private static final long EPOCH = -2092590;                 // 1 Tishrei of the year 1

    private static boolean leap(int y) { return (7L * y + 1) % 19 < 7; }

    /** 1 Tishrei. */
    static long newYear(int y) {
        long before = raw(y - 1), at = raw(y), after = raw(y + 1);
        int fix = after - at == 356 ? 2 : at - before == 382 ? 1 : 0;
        return EPOCH + at + fix;
    }

    private static long raw(int y) {
        long months = (235L * y - 234) / 19, parts = 12084 + 13753 * months, day = 29 * months + parts / 25920;
        return 3 * (day + 1) % 7 < 3 ? day + 1 : day;
    }

    /** The day a month begins. Months from Nissan = 1 to Elul = 6, in the spring and summer of year y. */
    private static long nissan(int y) { return newYear(y + 1) - 177; }          // Nissan to Elul is always 177 days

    static int year(long day) {
        int y = (int) ((day - EPOCH) * 98496L / 35975351L) + 1;
        while (newYear(y + 1) <= day) y++;
        while (newYear(y) > day) y--;
        return y;
    }

    /** 0 = Sunday. */
    static int weekday(long day) { return (int) Math.floorMod(day + 4, 7L); }

    static long today() {
        Calendar c = Calendar.getInstance();
        return Math.floorDiv(c.getTimeInMillis() + c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET), 86400000L);
    }

    /** One day of Yom Tov instead of two, and the parsha that goes with it. */
    static boolean israel() { return java.util.TimeZone.getDefault().getID().matches("Asia/(Jerusalem|Tel_Aviv|Hebron|Gaza)|Israel"); }

    // ---- daf ----

    private static final String[] MASECHTOS = {"Berachos", "Shabbos", "Eruvin", "Pesachim", "Shekalim", "Yoma", "Sukkah", "Beitzah", "Rosh Hashanah", "Taanis", "Megillah", "Moed Katan",
            "Chagigah", "Yevamos", "Kesubos", "Nedarim", "Nazir", "Sotah", "Gittin", "Kiddushin", "Bava Kamma", "Bava Metzia", "Bava Basra", "Sanhedrin", "Makkos", "Shevuos", "Avodah Zarah",
            "Horayos", "Zevachim", "Menachos", "Chullin", "Bechoros", "Arachin", "Temurah", "Kerisus", "Meilah", "Niddah"};
    /** Days each takes. */
    private static final int[] DAFIM = {63, 156, 104, 120, 21, 87, 55, 39, 34, 30, 31, 28, 26, 121, 111, 90, 65, 48, 89, 81, 118, 118, 175, 112, 23, 48, 75, 13, 119, 109, 141, 60, 33, 33, 27, 36, 72};
    private static final long CYCLE = 18266;                      // 5 January 2020, Berachos 2

    /** "Zevachim 45" */
    static String daf(long day) {
        int n = (int) Math.floorMod(day - CYCLE, 2711L);
        for (int i = 0; i < DAFIM.length; i++) {
            if (n < DAFIM[i]) return (DAFIM[i] == 36 && n > 20 ? n < 24 ? "Kinnim" : n < 32 ? "Tamid" : "Middos" : MASECHTOS[i]) + " " + (n + 2);
            n -= DAFIM[i];
        }
        return "";
    }

    // ---- parsha ----

    private static final String[] PARSHA = {"Bereishis", "Noach", "Lech Lecha", "Vayeira", "Chayei Sarah", "Toldos", "Vayeitzei", "Vayishlach", "Vayeishev", "Mikeitz", "Vayigash", "Vayechi",
            "Shemos", "Vaera", "Bo", "Beshalach", "Yisro", "Mishpatim", "Terumah", "Tetzaveh", "Ki Sisa", "Vayakhel", "Pekudei", "Vayikra", "Tzav", "Shemini", "Tazria", "Metzora",
            "Acharei Mos", "Kedoshim", "Emor", "Behar", "Bechukosai", "Bamidbar", "Naso", "Behaaloscha", "Shelach", "Korach", "Chukas", "Balak", "Pinchas", "Matos", "Masei", "Devarim",
            "Vaeschanan", "Eikev", "Reeh", "Shoftim", "Ki Seitzei", "Ki Savo", "Nitzavim", "Vayeilech", "Haazinu"};

    private static long shabbos(long day) { return day + 6 - weekday(day); }

    /** No parsha is read: the Shabbos is Yom Tov or Chol HaMoed. */
    private static boolean yomTov(long day, boolean il) {
        int y = year(day);
        long t = day - newYear(y) + 1, n = day - nissan(y) + 1;
        return t <= 2 || t == 10 || t >= 15 && t <= (il ? 22 : 23) || n >= 15 && n <= (il ? 21 : 22) || n == 65 || !il && n == 66;      // 6 and 7 Sivan
    }

    /** The parsha of the coming Shabbos on which one is read, one name or two. */
    static String[] parsha(long day, boolean il) {
        long s = shabbos(day);
        while (yomTov(s, il)) s += 7;
        int y = year(s);
        long first = shabbos(newYear(y) + 22);                     // Bereishis: the first Shabbos after Simchas Torah
        if (s < first) {                                           // between Rosh Hashanah and Sukkos
            boolean split = weekday(newYear(y)) == 1 || weekday(newYear(y)) == 2;
            return new String[]{PARSHA[split && s < newYear(y) + 9 ? 51 : 52]};
        }
        long pesach = nissan(y) + 14, end = newYear(y + 1);
        boolean leap = leap(y), nextSplit = weekday(end) == 1 || weekday(end) == 2;
        java.util.Set<Integer> pairs = new java.util.HashSet<>();     // the first of two read together
        if (!leap) { pairs.add(21); pairs.add(26); pairs.add(28); pairs.add(31); }
        if (!leap && weekday(newYear(y)) == 4 && weekday(pesach) == 0) pairs.remove(21);
        if (!leap && il && weekday(pesach) == 6) pairs.remove(31);
        if (!il && weekday(pesach) == 4) pairs.add(38);
        if (!(leap && (weekday(newYear(y)) == 4 || il && weekday(pesach) == 6))) pairs.add(41);
        if (!nextSplit) pairs.add(50);
        int p = 0;
        for (long d = first; d < s; d += 7) if (!yomTov(d, il)) p += pairs.contains(p) ? 2 : 1;
        if (p >= PARSHA.length) return new String[0];
        return pairs.contains(p) ? new String[]{PARSHA[p], PARSHA[p + 1]} : new String[]{PARSHA[p]};
    }

    // ---- Yom Tov ----

    /** What to look for as a Yom Tov comes near or is here; null on ordinary days. */
    static String season(long day) {
        int y = year(day);
        long t = day - newYear(y) + 1, n = day - nissan(y) + 1, e = newYear(y + 1) - day;      // days into Tishrei, into Nissan, and to Rosh Hashanah
        if (t <= 2 || e <= 14) return "Rosh Hashanah";
        if (t <= 10) return "Yom Kippur";
        if (t <= 23) return "Sukkos";
        long kislev = newYear(y) + 59 + (newYear(y + 1) - newYear(y) - (leap(y) ? 383 : 353) == 2 ? 1 : 0);       // Cheshvan has 30 days in a full year
        long c = day - (kislev + 24);
        if (c >= -10 && c < 8) return "Chanukah";
        if (n >= -29 && n <= -14) return "Purim";                    // to 15 Adar (1 Nissan is 1)
        if (n > -14 && n <= 22) return "Pesach";
        if (n >= 52 && n <= 66) return "Shavuos";
        if (n >= 107 && n <= 127) return "Tisha B'Av";               // to 9 Av
        return null;
    }
}
