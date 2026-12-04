package et.epl.service;

import et.epl.dto.StandingRow;
import et.epl.repository.LeagueQueries.ClubScore;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StandingsCalculatorTest {

    private static StandingRow row(String name, int points, int gf, int ga) {
        return new StandingRow(0, name.hashCode(), name, null, 0, 0, 0, 0, gf, ga, gf - ga, points, List.of());
    }

    @Test
    void orderedByPointsThenGoalDifferenceThenGoalsForThenName() {
        List<StandingRow> table = StandingsCalculator.sortAndRank(List.of(
                row("Delta", 10, 8, 6),      // GD +2, GF 8
                row("Alpha", 10, 6, 4),      // GD +2, GF 6
                row("Bravo", 12, 3, 5),      // most points
                row("Echo", 10, 9, 4),       // GD +5
                row("Charlie", 10, 8, 6),    // same as Delta -> name decides
                row("Foxtrot", 0, 0, 0)));   // played nothing
        assertEquals(List.of("Bravo", "Echo", "Charlie", "Delta", "Alpha", "Foxtrot"),
                table.stream().map(StandingRow::clubName).toList());
        assertEquals(List.of(1, 2, 3, 4, 5, 6), table.stream().map(StandingRow::position).toList());
    }

    @Test
    void formIsTheLastFiveResultsNewestFirst() {
        LocalDateTime d = LocalDateTime.of(2026, 10, 1, 16, 0);
        // given in random order: 7 matches, only the newest 5 count
        List<ClubScore> scores = List.of(
                new ClubScore(1, 0, 3, d.plusWeeks(1)),   // L  (too old)
                new ClubScore(1, 2, 1, d.plusWeeks(6)),   // W  newest
                new ClubScore(1, 1, 1, d.plusWeeks(4)),   // D
                new ClubScore(1, 0, 0, d),                // D  (too old)
                new ClubScore(1, 0, 2, d.plusWeeks(5)),   // L
                new ClubScore(1, 3, 0, d.plusWeeks(3)),   // W
                new ClubScore(1, 1, 2, d.plusWeeks(2)));  // L
        assertEquals(List.of("W", "L", "D", "W", "L"), StandingsCalculator.form(scores));
        assertEquals(List.of(), StandingsCalculator.form(List.of()));
    }

    @Test
    void resultLetters() {
        assertEquals("W", StandingsCalculator.result(3, 1));
        assertEquals("D", StandingsCalculator.result(2, 2));
        assertEquals("L", StandingsCalculator.result(0, 1));
    }
}
