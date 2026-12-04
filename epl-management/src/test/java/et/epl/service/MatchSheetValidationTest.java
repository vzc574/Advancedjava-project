package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.entity.enums.CardType;
import et.epl.entity.enums.GoalType;
import et.epl.entity.enums.PlayerStatus;
import et.epl.entity.enums.Position;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** MatchResultService.validate: the football rules of the match sheet and the ratings. */
class MatchSheetValidationTest {

    private static final int HOME = 1;
    private static final int AWAY = 2;

    private MatchResultService service;
    private Map<Integer, MatchResultService.SquadPlayer> squad;
    private List<MatchResultService.LineupEntry> lineup;

    @BeforeEach
    void setUp() {
        AppProperties app = mock(AppProperties.class);
        when(app.match()).thenReturn(new AppProperties.Match(7, 7, 130));
        when(app.discipline()).thenReturn(new AppProperties.Discipline(5, 1, 1, 1));
        service = new MatchResultService(null, null, null, null, null, null, new RatingCalculator(),
                new SuspensionCalculator(new AppProperties.Discipline(5, 1, 1, 1)), null, null, null, app, null);
        squad = new HashMap<>();
        lineup = new ArrayList<>();
        // home players 101..114, away 201..214; 101/201 are goalkeepers, x02-x05 defenders, x10/x11 forwards
        for (int club : List.of(HOME, AWAY)) {
            for (int i = 1; i <= 14; i++) {
                int id = club * 100 + i;
                Position pos = i == 1 ? Position.GK : i <= 5 ? Position.DEF : i <= 9 ? Position.MID : Position.FWD;
                squad.put(id, new MatchResultService.SquadPlayer(id, "P" + id, club, pos, PlayerStatus.ACTIVE));
                if (i <= 11) {
                    lineup.add(new MatchResultService.LineupEntry(club, id, true, 90, 0, 0));
                }
            }
        }
    }

    private MatchResultService.SheetInput input(int hs, int as, List<MatchResultService.GoalEntry> goals,
                                                List<MatchResultService.CardEntry> cards) {
        return new MatchResultService.SheetInput(HOME, "Home FC", AWAY, "Away FC", hs, as, squad, Set.of(), lineup, goals, cards);
    }

    private static MatchResultService.GoalEntry goal(int minute, int scorer, Integer assist, GoalType type) {
        return new MatchResultService.GoalEntry(minute, scorer, assist, type);
    }

    private List<String> errors(MatchResultService.SheetInput in) {
        return assertThrows(MatchResultService.MatchSheetException.class, () -> service.validate(in)).getErrors();
    }

    private static boolean any(List<String> errors, String part) {
        return errors.stream().anyMatch(e -> e.contains(part));
    }

    private static MatchResultService.PlayerLine line(MatchResultService.Computed c, int playerId) {
        return c.lines().stream().filter(l -> l.player().id() == playerId).findFirst().orElseThrow();
    }

    @Test
    void validSheetComputesStats() {
        var c = service.validate(input(1, 0, List.of(goal(30, 110, 108, GoalType.NORMAL)), List.of()));
        assertEquals(22, c.lines().size());
        assertEquals(1, line(c, 110).goals());
        assertEquals(1, line(c, 108).assists());
        assertTrue(line(c, 101).cleanSheet(), "home goalkeeper kept a clean sheet");
        assertFalse(line(c, 201).cleanSheet());
    }

    @Test
    void scoreMismatch() {
        var e = errors(input(2, 0, List.of(goal(30, 110, null, GoalType.NORMAL)), List.of()));
        assertTrue(any(e, "Home FC scored 2 but 1 goal(s)"), e.toString());
    }

    @Test
    void ownGoalCountsForTheOtherClub() {
        // away defender 202 scores an own goal: 1-0 for HOME
        var c = service.validate(input(1, 0, List.of(goal(40, 202, null, GoalType.OWN_GOAL)), List.of()));
        assertEquals(HOME, c.goals().get(0).forClubId());
        assertEquals(1, line(c, 202).ownGoals());
        assertEquals(0, line(c, 202).goals());
        // the same own goal entered as an away goal is a score mismatch
        assertFalse(errors(input(0, 1, List.of(goal(40, 202, null, GoalType.OWN_GOAL)), List.of())).isEmpty());
    }

    @Test
    void scorerNotOnTheSheet() {
        var e = errors(input(1, 0, List.of(goal(30, 113, null, GoalType.NORMAL)), List.of()));   // 113 is not on the sheet
        assertTrue(any(e, "is not on the match sheet"), e.toString());
    }

    @Test
    void scorerAndAssistMustDiffer() {
        var e = errors(input(1, 0, List.of(goal(30, 110, 110, GoalType.NORMAL)), List.of()));
        assertTrue(any(e, "scorer and assist must be different"), e.toString());
    }

    @Test
    void goalAfterRedCard() {
        var e = errors(input(1, 0, List.of(goal(80, 110, null, GoalType.NORMAL)),
                List.of(new MatchResultService.CardEntry(110, 60, CardType.RED))));
        assertTrue(any(e, "after the red card at minute 60"), e.toString());
    }

    @Test
    void secondYellowBecomesRed() {
        var c = service.validate(input(0, 0, List.of(), List.of(
                new MatchResultService.CardEntry(105, 20, CardType.YELLOW),
                new MatchResultService.CardEntry(105, 70, CardType.YELLOW))));
        assertEquals(CardType.YELLOW, c.cards().get(0).type());
        assertEquals(CardType.RED, c.cards().get(1).type());
        assertTrue(c.cards().get(1).secondYellow());
        assertTrue(line(c, 105).redCard());
        assertEquals(1, line(c, 105).yellowCards());
    }

    @Test
    void threeYellowsRejected() {
        var e = errors(input(0, 0, List.of(), List.of(
                new MatchResultService.CardEntry(105, 20, CardType.YELLOW),
                new MatchResultService.CardEntry(105, 50, CardType.YELLOW),
                new MatchResultService.CardEntry(105, 70, CardType.YELLOW))));
        assertTrue(any(e, "at most 2"), e.toString());
    }

    @Test
    void suspendedPlayerRejected() {
        squad.put(105, new MatchResultService.SquadPlayer(105, "P105", HOME, Position.DEF, PlayerStatus.SUSPENDED));
        var e = errors(input(0, 0, List.of(), List.of()));
        assertTrue(any(e, "P105 is SUSPENDED"), e.toString());
        // on an edit, a player suspended because of THIS match may stay on the sheet
        var in = new MatchResultService.SheetInput(HOME, "Home FC", AWAY, "Away FC", 0, 0, squad, Set.of(105), lineup, List.of(), List.of());
        service.validate(in);
    }

    @Test
    void elevenStartersAndMaxSubs() {
        lineup.removeIf(l -> l.playerId() == 111);
        var e = errors(input(0, 0, List.of(), List.of()));
        assertTrue(any(e, "Home FC: exactly 11 starters"), e.toString());
    }

    @Test
    void ratingsUseTheWinAndLossBonus() {
        // 1-0: identical midfielders on both sides, no events: 6.0 + 0.3 (win) vs 6.0 - 0.3 (loss)
        var c = service.validate(input(1, 0, List.of(goal(30, 110, null, GoalType.NORMAL)), List.of()));
        assertEquals(new BigDecimal("6.3"), line(c, 106).rating());
        assertEquals(new BigDecimal("5.7"), line(c, 206).rating());
        assertEquals(new BigDecimal("7.3"), line(c, 110).rating(), "goal +1.0 and win +0.3");
        // a draw: no bonus
        var d = service.validate(input(0, 0, List.of(), List.of()));
        assertEquals(new BigDecimal("6.0"), line(d, 106).rating());
    }
}
