package et.epl.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Money as the pages show it: "ETB 25,000" (and "ETB 25,000.50" when there are cents). */
public final class Money {

    private Money() {
    }

    public static String format(BigDecimal amount) {
        if (amount == null) {
            return "-";
        }
        BigDecimal value = amount.setScale(2, RoundingMode.HALF_UP);
        boolean wholeNumber = value.remainder(BigDecimal.ONE).signum() == 0;
        DecimalFormat format = new DecimalFormat(wholeNumber ? "#,##0" : "#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));
        String text = format.format(value.abs());
        return (value.signum() < 0 ? "- ETB " : "ETB ") + text;
    }
}
