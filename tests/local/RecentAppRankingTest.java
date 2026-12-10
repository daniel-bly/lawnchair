package app.lawnchair.allapps.suggestions;

import java.util.List;
import java.util.Map;

import app.lawnchair.allapps.suggestions.RecentAppRanking.Candidate;

final class RecentAppRankingTest {
    public static void main(String[] args) {
        var apps = List.of(
                new Candidate("chat/Main", "chat", 20),
                new Candidate("chat/Alt", "chat", 0),
                new Candidate("mail/Main", "mail", 50),
                new Candidate("camera/Main", "camera", 0),
                new Candidate("clock/Main", "clock", 110));
        assertRank("mixed sources, invalid times, and one icon per package", apps,
                Map.of("chat", 70L, "camera", 90L, "unknown", 95L, "mail", 101L),
                List.of("camera/Main", "chat/Main", "mail/Main"));
        assertRank("no or revoked Usage Access", apps, Map.of(),
                List.of("mail/Main", "chat/Main"));
        assertRank("no history", List.of(new Candidate("chat/Main", "chat", 0)),
                Map.of(), List.of());
        assertRank("hidden, removed and non-launchable apps absent from eligible input",
                List.of(new Candidate("mail/Main", "mail", 20)),
                Map.of("chat", 90L, "non-launchable", 50L, "removed", 60L), List.of("mail/Main"));
        assertRank("deterministic timestamp tie",
                List.of(new Candidate("chat/Main", "chat", 20), new Candidate("chat/Alt", "chat", 20)),
                Map.of("chat", 70L), List.of("chat/Alt"));
        System.out.println("5 recent app ranking checks passed");
    }

    private static void assertRank(String description, List<Candidate> candidates,
            Map<String, Long> foreground, List<String> expected) {
        var actual = RecentAppRanking.rank(candidates, foreground, 100);
        if (!actual.equals(expected)) {
            throw new AssertionError(description + ": expected " + expected + ", got " + actual);
        }
    }
}
