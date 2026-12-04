package et.epl.service;

import et.epl.entity.enums.Position;
import et.epl.service.RatingCalculator.MatchPerformance;
import et.epl.service.RatingCalculator.MatchResult;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RatingCalculatorTest {

    private final RatingCalculator calculator = new RatingCalculator();

    private static MatchPerformance perf(Position pos, int minutes, int goals, int assists, int shots, int saves,
                                         int ownGoals, int yellows, boolean red, boolean cleanSheet, MatchResult result) {
        return new MatchPerformance(pos, minutes, goals, assists, shots, saves, ownGoals, yellows, red, cleanSheet, result);
    }

    private static void assertRating(String expected, BigDecimal actual) {
        assertEquals(new BigDecimal(expected), actual);
    }

    @Test
    void normalPlayerDrawNothingSpecialGetsBaseRating() {
        // midfielder, 90 minutes, 1 shot on target, draw: 6.0 + 0.2 = 6.2
        assertRating("6.2", calculator.calculate(perf(Position.MID, 90, 0, 0, 1, 0, 0, 0, false, false, MatchResult.DRAW)));
        // 6.0 + 0.6 + 0.2 must be exactly 6.8 (a double would give 6.799999...)
        assertRating("6.8", calculator.calculate(perf(Position.MID, 90, 0, 1, 1, 0, 0, 0, false, false, MatchResult.DRAW)));
    }

    @Test
    void strikerHatTrickIsLimitedToTen() {
        // 6.0 + 3 goals 3.0 + 1 assist 0.6 + 5 shots 1.0 + win 0.3 = 10.9 -> limited to 10.0
        assertRating("10.0", calculator.calculate(perf(Position.FWD, 90, 3, 1, 5, 0, 0, 0, false, false, MatchResult.WIN)));
        // hat-trick in a lost match with a yellow: 6.0 + 3.0 + 0.6 (3 shots) - 0.5 - 0.3 = 8.8
        assertRating("8.8", calculator.calculate(perf(Position.FWD, 90, 3, 0, 3, 0, 0, 1, false, false, MatchResult.LOSS)));
    }

    @Test
    void goalkeeperCleanSheetWithSaves() {
        // 6.0 + clean sheet 1.0 + 4 saves 1.2 + win 0.3 = 8.5
        assertRating("8.5", calculator.calculate(perf(Position.GK, 90, 0, 0, 0, 4, 0, 0, false, true, MatchResult.WIN)));
        // clean sheet only counts after 60 minutes: 59 minutes, 2 saves, draw = 6.0 + 0.6 = 6.6
        assertRating("6.6", calculator.calculate(perf(Position.GK, 59, 0, 0, 0, 2, 0, 0, false, true, MatchResult.DRAW)));
        // saves count only for goalkeepers, clean sheet only for GK/DEF: a midfielder gets neither
        assertRating("6.0", calculator.calculate(perf(Position.MID, 90, 0, 0, 0, 3, 0, 0, false, true, MatchResult.DRAW)));
        // a defender gets the clean sheet bonus: 6.0 + 1.0 = 7.0
        assertRating("7.0", calculator.calculate(perf(Position.DEF, 90, 0, 0, 0, 0, 0, 0, false, true, MatchResult.DRAW)));
    }

    @Test
    void redCard() {
        // defender sent off after 35 minutes, team lost: 6.0 - 2.0 - 0.3 = 3.7
        assertRating("3.7", calculator.calculate(perf(Position.DEF, 35, 0, 0, 0, 0, 0, 0, true, false, MatchResult.LOSS)));
        // second yellow = red: 6.0 - 1.0 (2 yellows) - 2.0 - 1.0 (own goal) - 0.3 = 1.7
        assertRating("1.7", calculator.calculate(perf(Position.DEF, 70, 0, 0, 0, 0, 1, 2, true, false, MatchResult.LOSS)));
        // never below 1.0: 6.0 - 1.0 - 2.0 - 3 own goals 3.0 - 0.3 = -0.3 -> 1.0
        assertRating("1.0", calculator.calculate(perf(Position.DEF, 70, 0, 0, 0, 0, 3, 2, true, false, MatchResult.LOSS)));
    }

    @Test
    void lessThanTwentyMinutesGivesNoRating() {
        assertNull(calculator.calculate(perf(Position.FWD, 19, 1, 0, 1, 0, 0, 0, false, false, MatchResult.WIN)));
        assertRating("7.5", calculator.calculate(perf(Position.FWD, 20, 1, 0, 1, 0, 0, 0, false, false, MatchResult.WIN)));
    }

    @Test
    void sampleDataInMigrationV2MatchesTheFormula() {
        // the calculated_rating values inserted by migration_v2.sql
        assertRating("9.1", calculator.calculate(perf(Position.FWD, 90, 2, 0, 4, 0, 0, 0, false, false, MatchResult.WIN)));
        assertRating("7.2", calculator.calculate(perf(Position.MID, 90, 0, 2, 1, 0, 0, 1, false, false, MatchResult.WIN)));
        assertRating("7.2", calculator.calculate(perf(Position.GK, 90, 0, 0, 0, 3, 0, 0, false, false, MatchResult.WIN)));
        assertRating("6.3", calculator.calculate(perf(Position.DEF, 90, 0, 0, 0, 0, 0, 0, false, false, MatchResult.WIN)));
        assertRating("7.1", calculator.calculate(perf(Position.MID, 90, 1, 0, 2, 0, 0, 0, false, false, MatchResult.LOSS)));
        assertRating("6.5", calculator.calculate(perf(Position.DEF, 90, 0, 0, 0, 0, 0, 1, false, true, MatchResult.DRAW)));
        assertRating("9.7", calculator.calculate(perf(Position.FWD, 90, 2, 1, 4, 0, 0, 0, false, false, MatchResult.WIN)));
        assertRating("7.7", calculator.calculate(perf(Position.MID, 90, 1, 0, 2, 0, 0, 0, false, false, MatchResult.WIN)));
        assertRating("6.9", calculator.calculate(perf(Position.GK, 90, 0, 0, 0, 2, 0, 0, false, false, MatchResult.WIN)));
        assertRating("5.3", calculator.calculate(perf(Position.DEF, 90, 0, 0, 0, 0, 1, 0, false, false, MatchResult.WIN)));
    }

    @Test
    void resultFromScore() {
        assertEquals(MatchResult.WIN, RatingCalculator.resultFor(2, 1));
        assertEquals(MatchResult.DRAW, RatingCalculator.resultFor(0, 0));
        assertEquals(MatchResult.LOSS, RatingCalculator.resultFor(1, 3));
    }
}
