package et.epl.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BudgetServiceTest {

    private static final LocalDate FROM = LocalDate.of(2026, 9, 1);
    private static final LocalDate TO = LocalDate.of(2027, 7, 1);   // exclusive: season = 10 months

    @Test
    void monthsOfTheSeason() {
        assertEquals(10, BudgetService.monthsBetween(FROM, TO));
        assertEquals(0, BudgetService.elapsedMonths(FROM, TO, LocalDate.of(2026, 8, 20)));
        assertEquals(1, BudgetService.elapsedMonths(FROM, TO, LocalDate.of(2026, 9, 5)));
        assertEquals(4, BudgetService.elapsedMonths(FROM, TO, LocalDate.of(2026, 12, 2)));   // Sep, Oct, Nov, Dec
        assertEquals(10, BudgetService.elapsedMonths(FROM, TO, LocalDate.of(2027, 8, 1)));
    }

    @Test
    void forecastIsActualPlusAverageMonthTimesMonthsLeft() {
        // 400,000 in 4 months -> 100,000 a month, 6 months left -> 1,000,000
        assertEquals(0, new BigDecimal("1000000").compareTo(BudgetService.forecast(new BigDecimal("400000"), 4, 10)));
        assertEquals(0, new BigDecimal("400000").compareTo(BudgetService.forecast(new BigDecimal("400000"), 10, 10)));
        assertEquals(0, BigDecimal.ZERO.compareTo(BudgetService.forecast(BigDecimal.ZERO, 0, 10)));
    }

    @Test
    void percentAndColour() {
        BigDecimal p = BudgetUsage.percent(new BigDecimal("1350000"), new BigDecimal("1500000"));
        assertEquals(new BigDecimal("90.0"), p);
        assertEquals("yellow", BudgetUsage.colour(p));
        assertEquals("red", BudgetUsage.colour(BudgetUsage.percent(new BigDecimal("1600000"), new BigDecimal("1500000"))));
        assertEquals("green", BudgetUsage.colour(BudgetUsage.percent(new BigDecimal("180000"), new BigDecimal("1500000"))));
    }
}
