package et.epl.service;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The round robin (circle method) for an even and an odd number of clubs. */
class FixtureGeneratorServiceTest {

    @ParameterizedTest
    @ValueSource(ints = {16, 15, 4, 5})
    void everyPairTwiceOnceAtHomeNoClubTwicePerWeek(int n) {
        List<Integer> clubs = IntStream.rangeClosed(1, n).boxed().toList();
        List<FixtureGeneratorService.Pairing> plan = FixtureGeneratorService.roundRobin(clubs);

        int weeks = n % 2 == 0 ? 2 * (n - 1) : 2 * n;
        assertEquals(weeks, FixtureGeneratorService.weeksFor(n));
        assertEquals(n * (n - 1), plan.size(), "every ordered pair (home, away) exactly once");
        assertEquals(weeks, plan.stream().mapToInt(FixtureGeneratorService.Pairing::week).max().orElse(0));

        Set<String> ordered = new HashSet<>();
        Map<Integer, Set<Integer>> clubsPerWeek = new HashMap<>();
        Map<Integer, Integer> homeGames = new HashMap<>();
        for (FixtureGeneratorService.Pairing p : plan) {
            assertTrue(p.homeId() != p.awayId());
            assertTrue(ordered.add(p.homeId() + "-" + p.awayId()), "pair twice with the same home club: " + p);
            Set<Integer> week = clubsPerWeek.computeIfAbsent(p.week(), k -> new HashSet<>());
            assertTrue(week.add(p.homeId()) && week.add(p.awayId()), "a club plays twice in week " + p.week());
            homeGames.merge(p.homeId(), 1, Integer::sum);
        }
        for (int a : clubs) {
            for (int b : clubs) {
                if (a != b) {
                    assertTrue(ordered.contains(a + "-" + b), a + " never hosts " + b);
                }
            }
            assertEquals(n - 1, homeGames.get(a), "club " + a + " plays n-1 home games");
        }
        // every week is full (an odd number of clubs: exactly one club rests)
        clubsPerWeek.values().forEach(w -> assertEquals(n % 2 == 0 ? n : n - 1, w.size()));
    }

    @ParameterizedTest
    @ValueSource(ints = {16, 15})
    void secondHalfMirrorsTheFirst(int n) {
        List<FixtureGeneratorService.Pairing> plan = FixtureGeneratorService.roundRobin(IntStream.rangeClosed(1, n).boxed().toList());
        int half = FixtureGeneratorService.weeksFor(n) / 2;
        for (FixtureGeneratorService.Pairing p : plan) {
            if (p.week() <= half) {
                assertTrue(plan.contains(new FixtureGeneratorService.Pairing(p.week() + half, p.awayId(), p.homeId())));
            }
        }
    }
}
