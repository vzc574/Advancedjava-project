package et.epl.service.alert;

import et.epl.config.AppProperties;
import et.epl.service.Money;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Rule 5: a budget category of the current season where the approved and paid expenses are above the planned amount. MEDIUM.
 */
@Component
public class BudgetOverRule implements AlertRule {

    private final AppProperties app;

    public BudgetOverRule(AppProperties app) {
        this.app = app;
    }

    @Override
    public String code() {
        return "BUDGET_OVER";
    }

    @Override
    public String title() {
        return "Budget category over 100%";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (AlertData.BudgetLine b : data.budgetLines()) {
            if (b.planned().signum() > 0 && b.actual().compareTo(b.planned()) > 0) {
                BigDecimal percent = b.actual().multiply(BigDecimal.valueOf(100)).divide(b.planned(), 0, RoundingMode.HALF_UP);
                alerts.add(new Alert(code() + ":club" + b.clubId() + ":" + b.season() + ":" + b.category(), code(), title(),
                        b.clubId(), b.clubName(), Severity.MEDIUM, b.category() + " budget at " + percent + "%",
                        "Season " + b.season() + ": spent " + Money.format(b.actual()) + " of " + Money.format(b.planned())
                                + " planned (" + Money.format(b.actual().subtract(b.planned())) + " over).",
                        b.actual().subtract(b.planned()), data.today(), Alert.clubLink(b.clubId(), "budget")));
            }
        }
        return alerts;
    }
}
