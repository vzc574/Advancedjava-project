package et.epl.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Budget usage percentage and its bar colour (director dashboard). */
public final class BudgetUsage {

    public static final String GREEN = "green";
    public static final String YELLOW = "yellow";
    public static final String RED = "red";

    private BudgetUsage() {
    }

    /** used / planned * 100 with one decimal; null when nothing was planned. */
    public static BigDecimal percent(BigDecimal used, BigDecimal planned) {
        if (planned == null || planned.signum() <= 0) {
            return null;
        }
        return used.multiply(BigDecimal.valueOf(100)).divide(planned, 1, RoundingMode.HALF_UP);
    }

    /** green below 80%, yellow from 80% to 100%, red above 100%. No plan at all = red (spending without a budget). */
    public static String colour(BigDecimal percent) {
        if (percent == null) {
            return RED;
        }
        if (percent.compareTo(BigDecimal.valueOf(100)) > 0) {
            return RED;
        }
        return percent.compareTo(BigDecimal.valueOf(80)) >= 0 ? YELLOW : GREEN;
    }
}
