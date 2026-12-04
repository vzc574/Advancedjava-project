package et.epl.service.alert;

import et.epl.config.AppProperties;
import et.epl.repository.OversightQueries;
import et.epl.service.Money;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Rule 11: the government funding recorded by the government differs from the GOVERNMENT income recorded by the club
 * (the reconciliation of government/funding). HIGH. The key contains both totals, so a new difference is a new alert.
 */
@Component
public class FundingMismatchRule implements AlertRule {

    private final AppProperties app;

    public FundingMismatchRule(AppProperties app) {
        this.app = app;
    }

    @Override
    public String code() {
        return "FUNDING_MISMATCH";
    }

    @Override
    public String title() {
        return "Government funding mismatch";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (OversightQueries.Reconciliation r : data.reconciliation()) {
            if (r.mismatch()) {
                alerts.add(new Alert(code() + ":club" + r.clubId() + ":" + r.governmentTotal().toPlainString() + ":"
                        + r.clubIncome().toPlainString(), code(), title(), r.clubId(), r.clubName(), Severity.HIGH,
                        "Funding mismatch: " + Money.format(r.difference().abs())
                                + (r.difference().signum() > 0 ? " not recorded by the club" : " more recorded by the club"),
                        "Government recorded " + Money.format(r.governmentTotal()) + ", the club recorded "
                                + Money.format(r.clubIncome()) + " as GOVERNMENT income.",
                        r.difference().abs(), data.today(), "/government/funding#reconciliation"));
            }
        }
        return alerts;
    }
}
