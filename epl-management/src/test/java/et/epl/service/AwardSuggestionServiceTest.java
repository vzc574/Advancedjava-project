package et.epl.service;

import et.epl.dto.players.PlayerStatRows.MonthTotal;
import et.epl.dto.players.PlayerStatRows.SeasonTotal;
import et.epl.service.AwardSuggestionService.YoungCandidate;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AwardSuggestionServiceTest {

    private static SeasonTotal total(int id, String pos, int age, long goals, long minutes, long cleanSheets, String rating) {
        return new SeasonTotal(id, "Player " + id, pos, age, 1, "Club", 10, minutes, goals, cleanSheets,
                rating == null ? null : new BigDecimal(rating));
    }

    @Test
    void topScorerTieBreakIsFewerMinutes() {
        var list = List.of(total(1, "FWD", 25, 7, 720, 0, "7.0"), total(2, "FWD", 25, 7, 650, 0, "6.5"),
                total(3, "MID", 25, 6, 300, 0, "8.0"));
        assertEquals(2, AwardSuggestionService.topScorer(list).orElseThrow().playerId());
        assertTrue(AwardSuggestionService.topScorer(List.of(total(4, "DEF", 25, 0, 900, 0, "7.0"))).isEmpty(),
                "nobody scored: no suggestion");
    }

    @Test
    void playerOfTheMonthNeedsTwoMatches() {
        var list = List.of(new MonthTotal(1, "One match", 1, "Club", 1, new BigDecimal("9.9")),
                new MonthTotal(2, "Two matches", 1, "Club", 2, new BigDecimal("7.5")),
                new MonthTotal(3, "Three matches", 1, "Club", 3, new BigDecimal("7.5")));
        // the 9.9 in ONE match does not count; 7.5 in 2 vs 7.5 in 3 -> more matches wins
        assertEquals(3, AwardSuggestionService.playerOfTheMonth(list).orElseThrow().playerId());
        assertTrue(AwardSuggestionService.playerOfTheMonth(List.of(list.get(0))).isEmpty());
    }

    @Test
    void bestGoalkeeperCleanSheetsThenRating() {
        var list = List.of(total(1, "GK", 25, 0, 900, 4, "6.8"), total(2, "GK", 25, 0, 900, 4, "7.2"),
                total(3, "DEF", 25, 0, 900, 8, "8.0"));
        assertEquals(2, AwardSuggestionService.bestGoalkeeper(list).orElseThrow().playerId());
    }

    @Test
    void youngPlayerMustBeUnder21() {
        var list = List.of(new YoungCandidate(1, "Twenty one", 1, "Club", 21, 10, new BigDecimal("9.0")),
                new YoungCandidate(2, "Twenty", 1, "Club", 20, 10, new BigDecimal("7.1")),
                new YoungCandidate(3, "Nineteen no overall", 1, "Club", 19, 3, null));
        assertEquals(2, AwardSuggestionService.youngPlayer(list).orElseThrow().playerId());
        assertTrue(AwardSuggestionService.youngPlayer(List.of(list.get(0), list.get(2))).isEmpty());
    }

    @Test
    void championOnlyWhenTheSeasonIsComplete() {
        assertTrue(AwardSuggestionService.seasonComplete(20, 20));
        assertFalse(AwardSuggestionService.seasonComplete(20, 19));
        assertFalse(AwardSuggestionService.seasonComplete(0, 0), "a season without fixtures is not complete");
    }

    @Test
    void monthsBeforeTheStartMonthBelongToTheSecondYear() {
        LocalDate start = LocalDate.of(2025, 9, 1);
        assertEquals(2025, AwardSuggestionService.yearOfMonth(start, 10));
        assertEquals(2026, AwardSuggestionService.yearOfMonth(start, 3));
    }
}
