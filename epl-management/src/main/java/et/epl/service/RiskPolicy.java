package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.entity.enums.PaymentMethod;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * "High risk" expenses get a red badge (and are used later by the government alerts):
 * amount >= app.risk.large-expense, or paid in CASH with amount >= app.risk.large-cash.
 * The limits are in application.properties.
 */
@Component
public class RiskPolicy {

    private final BigDecimal largeExpense;
    private final BigDecimal largeCash;

    @Autowired
    public RiskPolicy(AppProperties app) {
        this(app.risk().largeExpense(), app.risk().largeCash());
    }

    /** For tests. */
    public RiskPolicy(BigDecimal largeExpense, BigDecimal largeCash) {
        this.largeExpense = largeExpense;
        this.largeCash = largeCash;
    }

    public boolean isHighRisk(BigDecimal amount, PaymentMethod method) {
        if (amount == null) {
            return false;
        }
        return amount.compareTo(largeExpense) >= 0
                || (method == PaymentMethod.CASH && amount.compareTo(largeCash) >= 0);
    }

    public BigDecimal getLargeExpense() {
        return largeExpense;
    }

    public BigDecimal getLargeCash() {
        return largeCash;
    }
}
