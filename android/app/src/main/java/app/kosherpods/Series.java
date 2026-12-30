package app.kosherpods;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tells shows that go through something in order (a masechta daf by daf, "Part 3", "Shiur 41") from ones where each episode stands alone. */
final class Series {
    private static final Pattern NUMBER = Pattern.compile("(?<![\\d.:/-])\\d{1,4}(?![\\d.:/-])"),
            DATE = Pattern.compile("(?i)\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?\\s+\\d{1,2}(st|nd|rd|th)?\\b|\\b\\d{1,2}(st|nd|rd|th)?\\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*"),
            EPISODE = Pattern.compile("(?i)(\\bep(isode)?\\b\\.?|#)\\s*:?\\s*#?\\d+");        // interviews are numbered too

    private static Set<Integer> numbers(String title) {
        Set<Integer> out = new HashSet<>();
        Matcher m = NUMBER.matcher(EPISODE.matcher(DATE.matcher(title).replaceAll(" ")).replaceAll(" "));
        while (m.find()) out.add(Integer.parseInt(m.group()));
        return out;
    }

    /** From a feed's episodes, newest first: do most follow on from the one before by number? */
    static boolean inOrder(List<Episode> l) {
        int pairs = 0, on = 0;
        for (int i = 0; i + 1 < l.size() && pairs < 30; i++) {
            Set<Integer> newer = numbers(l.get(i).title), older = numbers(l.get(i + 1).title);
            pairs++;
            for (int n : newer) if (older.contains(n - 1) && !older.contains(n)) { on++; break; }
        }
        return pairs >= 4 && on * 10 >= pairs * 6;
    }
}
