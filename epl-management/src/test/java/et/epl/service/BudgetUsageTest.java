package et.epl.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class BudgetUsageTest {

    @Test
    void percentWithOneDecimal() {
        assertEquals(new BigDecimal("12.0"), BudgetUsage.percent(new BigDecimal("180000"), new BigDecimal("1500000")));
        assertEquals(new BigDecimal("33.3"), BudgetUsage.percent(new BigDecimal("1"), new BigDecimal("3")));
        assertNull(BudgetUsage.percent(new BigDecimal("100"), BigDecimal.ZERO), "nothing planned");
    }

    @Test
    void colourGreenYellowRed() {
        assertEquals("green", BudgetUsage.colour(new BigDecimal("0")));
        assertEquals("green", BudgetUsage.colour(new BigDecimal("79.9")));
        assertEquals("yellow", BudgetUsage.colour(new BigDecimal("80.0")), "80% is yellow (green is below 80%)");
        assertEquals("yellow", BudgetUsage.colour(new BigDecimal("100.0")));
        assertEquals("red", BudgetUsage.colour(new BigDecimal("100.1")));
        assertEquals("red", BudgetUsage.colour(null), "spending without a plan");
    }
}
