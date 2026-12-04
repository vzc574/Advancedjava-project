package et.epl.service.alert;

import et.epl.config.AppProperties;
import et.epl.repository.OversightQueries;
import et.epl.service.ViewDates;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import java.time.temporal.ChronoUnit;

/**
 * Rule 8: a sponsor or TV payment not received more than app.alerts.overdue-days (30) after its due date. MEDIUM.
 * League contracts (no club) give a league alert.
 */
@Component
public class CommercialOverdueRule implements AlertRule {

    private final AppProperties app;

    public CommercialOverdueRule(AppProperties app) {
        this.app = app;
    }

    @Override
    public String code() {
        return "COMMERCIAL_OVERDUE";
    }

    @Override
    public String title() {
        return "Sponsor or TV payment overdue";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        int days = app.alerts().overdueDays();
        List<Alert> alerts = new ArrayList<>();
        for (OversightQueries.CommercialRow p : data.overduePayments(data.today().minusDays(days))) {
            long late = ChronoUnit.DAYS.between(p.dueDate(), data.today());
            alerts.add(new Alert(code() + ":payment" + p.paymentId(), code(), title(), p.clubId(), p.clubName(), Severity.MEDIUM,
                    p.type() + " payment from " + p.sponsorName() + " overdue",
                    "Due " + ViewDates.date(p.dueDate()) + ", not received after " + late + " days.",
                    p.amount(), p.dueDate(), Alert.clubLink(p.clubId(), "commercial")));
        }
        return alerts;
    }
}
