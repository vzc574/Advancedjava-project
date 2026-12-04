package et.epl.service;

import et.epl.config.AppProperties;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The ban rules (application.properties: 5 yellows -> 1, direct red -> 1, second yellow -> 1) and serving them. */
class SuspensionCalculatorTest {

    private final SuspensionCalculator calc = new SuspensionCalculator(new AppProperties.Discipline(5, 1, 1, 1));

    private static SuspensionCalculator.MatchKey m(int day) {
        return new SuspensionCalculator.MatchKey(LocalDateTime.of(2026, 10, day, 16, 0), day);
    }

    private static List<SuspensionCalculator.MatchKey> matches(int... days) {
        List<SuspensionCalculator.MatchKey> list = new ArrayList<>();
        for (int d : days) {
            list.add(m(d));
        }
        return list;
    }

    @Test
    void fifthYellowGivesOneMatch() {
        assertEquals(0, calc.yellowBan(4));
        assertEquals(1, calc.yellowBan(5));
        assertEquals(0, calc.yellowBan(6));
        assertEquals(1, calc.yellowBan(10));
        assertTrue(calc.oneMoreYellowIsBan(4), "the warning at 4 yellows");
        assertFalse(calc.oneMoreYellowIsBan(3));
    }

    @Test
    void redCards() {
        assertEquals(1, calc.directRedBan());
        assertEquals(1, calc.secondYellowBan());
    }

    @Test
    void banStartsWithTheNextMatchAndIsServed() {
        var ban = List.of(new SuspensionCalculator.Ban(m(1), 1));   // red card in the match of day 1
        assertEquals(1, SuspensionCalculator.remaining(matches(1), ban), "the card's own match does not count");
        assertEquals(0, SuspensionCalculator.remaining(matches(1, 8), ban), "served in the next played match");
        var two = List.of(new SuspensionCalculator.Ban(m(1), 2));
        assertEquals(1, SuspensionCalculator.remaining(matches(1, 8), two));
        assertEquals(0, SuspensionCalculator.remaining(matches(1, 8, 15), two));
    }

    @Test
    void manualExtraBanAndReduction() {
        var bans = List.of(new SuspensionCalculator.Ban(m(1), 1), new SuspensionCalculator.Ban(m(1), 2));  // red + 2 extra
        assertEquals(3, SuspensionCalculator.remaining(matches(1), bans));
        var reduced = new ArrayList<>(bans);
        reduced.add(new SuspensionCalculator.Ban(m(1), -2));                                                  // appeal
        assertEquals(1, SuspensionCalculator.remaining(matches(1), reduced));
        assertEquals(0, SuspensionCalculator.remaining(matches(1), List.of(new SuspensionCalculator.Ban(m(1), -5))),
                "never below 0");
    }

    @Test
    void recalculationAfterAnEditThatRemovesTheCard() {
        // the result of day 8 is edited: the red card of day 8 is removed, so only the day-1 ban remains (served on day 8)
        var before = List.of(new SuspensionCalculator.Ban(m(1), 1), new SuspensionCalculator.Ban(m(8), 1));
        var after = List.of(new SuspensionCalculator.Ban(m(1), 1));
        assertEquals(1, SuspensionCalculator.remaining(matches(1, 8), before));
        assertEquals(0, SuspensionCalculator.remaining(matches(1, 8), after));
    }
}
