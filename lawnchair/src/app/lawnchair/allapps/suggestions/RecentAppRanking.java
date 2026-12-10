package app.lawnchair.allapps.suggestions;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Ranks eligible launcher activities by their latest foreground or launcher launch time. */
final class RecentAppRanking {
    record Candidate(String key, String packageName, long lastLaunch) {}

    static List<String> rank(List<Candidate> candidates, Map<String, Long> foreground, long now) {
        var ordered = new ArrayList<>(candidates);
        ordered.sort(Comparator.<Candidate>comparingLong(app -> lastUsed(app, foreground, now))
                .thenComparingLong(app -> validTime(app.lastLaunch(), now))
                .reversed()
                .thenComparing(Candidate::key));

        var packages = new HashSet<String>();
        var keys = new ArrayList<String>();
        for (Candidate app : ordered) {
            if (lastUsed(app, foreground, now) == 0) break;
            if (packages.add(app.packageName())) keys.add(app.key());
        }
        return keys;
    }

    private static long lastUsed(Candidate app, Map<String, Long> foreground, long now) {
        return Math.max(validTime(app.lastLaunch(), now),
                validTime(foreground.getOrDefault(app.packageName(), 0L), now));
    }

    private static long validTime(long time, long now) {
        return time > 0 && time <= now ? time : 0;
    }
}
