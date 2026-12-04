package et.epl.service.alert;

import et.epl.config.AppProperties;
import et.epl.repository.OversightQueries;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import java.math.BigDecimal;

/**
 * Rule 2: an expense of app.risk.large-expense (500,000) or more, or a CASH expense of app.risk.large-cash (50,000)
 * or more. HIGH for cash, MEDIUM otherwise.
 */
@Component
public class HighRiskExpenseRule implements AlertRule {

    private final AppProperties app;

    public HighRiskExpenseRule(AppProperties app) {
        this.app = app;
    }

    @Override
    public String code() {
        return "HIGH_RISK_EXPENSE";
    }

    @Override
    public String title() {
        return "High-risk or large cash expense";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        BigDecimal large = app.risk().largeExpense();
        BigDecimal cash = app.risk().largeCash();
        List<Alert> alerts = new ArrayList<>();
        for (OversightQueries.ExpenseRow e : data.expenses()) {
            boolean isCash = "CASH".equals(e.paymentMethod());
            boolean bigCash = isCash && e.amount().compareTo(cash) >= 0;
            if (e.amount().compareTo(large) >= 0 || bigCash) {
                alerts.add(new Alert(code() + ":exp" + e.id(), code(), title(), e.clubId(), e.clubName(),
                        bigCash ? Severity.HIGH : Severity.MEDIUM,
                        (bigCash ? "Large cash expense: " : "High-risk expense: ") + e.description(),
                        e.category() + ", " + (e.paymentMethod() == null ? "method not set" : e.paymentMethod()) + ", status "
                                + e.status() + ", requested by " + e.requesterName()
                                + (e.approverName() == null ? "" : ", approved by " + e.approverName()) + ".",
                        e.amount(), e.requestDate() == null ? null : e.requestDate().toLocalDate(),
                        Alert.clubLink(e.clubId(), "expenses")));
            }
        }
        return alerts;
    }
}
