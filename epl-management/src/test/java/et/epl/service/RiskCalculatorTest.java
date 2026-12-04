package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.service.RiskCalculator.RiskAssessment;
import et.epl.service.RiskCalculator.RiskInput;
import et.epl.service.RiskCalculator.RiskLevel;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiskCalculatorTest {

    // the same limits as application.properties
    private final RiskCalculator calculator = new RiskCalculator(new AppProperties.Risk(
            new BigDecimal("500000"), new BigDecimal("50000"), 3, 3, 100, 3, 1, 1, 80, 2, 1));

    private RiskAssessment assess(long unpaid2Plus, long highRisk, String spentPercent, long complaints) {
        return calculator.assess(new RiskInput(unpaid2Plus, highRisk,
                spentPercent == null ? null : new BigDecimal(spentPercent), complaints));
    }

    @Test
    void greenWhenNothingIsWrong() {
        RiskAssessment r = assess(0, 0, "45.0", 2);    // 2 complaints is below the red limit and not a yellow rule
        assertEquals(RiskLevel.GREEN, r.level());
        assertTrue(r.reasons().isEmpty());
        assertEquals(RiskLevel.GREEN, assess(0, 0, null, 0).level(), "no funding -> no spending rule");
        assertEquals(RiskLevel.GREEN, assess(0, 0, "80.0", 0).level(), "exactly 80% is not 'over 80%'");
    }

    @Test
    void yellowCases() {
        assertEquals(RiskLevel.YELLOW, assess(1, 0, "10", 0).level());
        assertEquals(RiskLevel.YELLOW, assess(0, 1, "10", 0).level());
        RiskAssessment spent = assess(0, 0, "80.1", 0);
        assertEquals(RiskLevel.YELLOW, spent.level());
        assertEquals("spent 80% of government funding", spent.reasons().get(0));
        RiskAssessment two = assess(2, 2, "95", 0);
        assertEquals(RiskLevel.YELLOW, two.level());
        assertEquals(3, two.reasons().size(), "every matching rule is listed");
    }

    @Test
    void redCases() {
        assertEquals(RiskLevel.RED, assess(3, 0, "10", 0).level());
        assertEquals(RiskLevel.RED, assess(0, 3, "10", 0).level());
        assertEquals(RiskLevel.RED, assess(0, 0, "100.5", 0).level());
        assertEquals(RiskLevel.RED, assess(0, 0, "10", 3).level());
        assertEquals(RiskLevel.YELLOW, assess(0, 0, "100.0", 0).level(), "exactly 100% is not 'over 100%'");
        RiskAssessment r = assess(4, 1, "120", 0);
        assertEquals(RiskLevel.RED, r.level());
        assertEquals(2, r.reasons().size(), "only the RED reasons are listed for a RED club");
        assertTrue(r.reasonsText().contains("4 players unpaid for 2+ months"));
    }
}
