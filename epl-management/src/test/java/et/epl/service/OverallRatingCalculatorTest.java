package et.epl.service;

import et.epl.service.OverallRatingCalculator.Tier;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class OverallRatingCalculatorTest {

    private final OverallRatingCalculator calc = new OverallRatingCalculator();

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    @Test
    void weightedFormSeasonCareer() {
        // 0.5 * 8.0 + 0.3 * 7.0 + 0.2 * 6.0 = 4.0 + 2.1 + 1.2 = 7.3
        assertEquals(d("7.3"), calc.overall(d("8.0"), d("7.0"), d("6.0"), 12));
        // one decimal, half up: 0.5 * 7.15 + 0.3 * 7.15 + 0.2 * 7.15 = 7.15 -> 7.2
        assertEquals(d("7.2"), calc.overall(d("7.15"), d("7.15"), d("7.15"), 5));
    }

    @Test
    void fewerThanFiveRatedMatchesHasNoOverall() {
        assertNull(calc.overall(d("9.0"), d("9.0"), d("9.0"), 4));
        assertNull(calc.overall(d("9.0"), d("9.0"), d("9.0"), 0));
        assertEquals(d("9.0"), calc.overall(d("9.0"), d("9.0"), d("9.0"), 5));
        assertNull(calc.tier(null));
    }

    @Test
    void missingSeasonCountsTheOtherWeightsProportionally() {
        // no match this season: (50 * 8.0 + 20 * 6.0) / 70 = 7.43 -> 7.4
        assertEquals(d("7.4"), calc.overall(d("8.0"), null, d("6.0"), 20));
        assertNull(calc.overall(null, null, null, 9));
    }

    @Test
    void alwaysBetweenOneAndTen() {
        assertEquals(d("10.0"), calc.overall(d("10.0"), d("10.0"), d("10.0"), 30));
        assertEquals(d("1.0"), calc.overall(d("1.0"), d("1.0"), d("1.0"), 30));
    }

    @Test
    void tierBoundaries() {
        assertEquals(Tier.BRONZE, calc.tier(d("1.0")));
        assertEquals(Tier.BRONZE, calc.tier(d("5.9")));
        assertEquals(Tier.SILVER, calc.tier(d("6.0")));
        assertEquals(Tier.SILVER, calc.tier(d("6.9")));
        assertEquals(Tier.GOLD, calc.tier(d("7.0")));
        assertEquals(Tier.GOLD, calc.tier(d("7.9")));
        assertEquals(Tier.ELITE, calc.tier(d("8.0")));
        assertEquals(Tier.ELITE, calc.tier(d("10.0")));
    }
}
