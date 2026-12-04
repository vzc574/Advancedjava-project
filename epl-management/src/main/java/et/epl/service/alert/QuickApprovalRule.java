package et.epl.service.alert;

import et.epl.config.AppProperties;
import et.epl.repository.OversightQueries;
import et.epl.service.ViewDates;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import java.time.Duration;

/**
 * Rule 12: an expense approved less than app.alerts.quick-approval-minutes (5) after it was requested (possible
 * rubber-stamping). LOW. Expenses created already approved by the system (trips, transfers) are not counted.
 */
@Component
public class QuickApprovalRule implements AlertRule {

    private final AppProperties app;

    public QuickApprovalRule(AppProperties app) {
        this.app = app;
    }

    @Override
    public String code() {
        return "QUICK_APPROVAL";
    }

    @Override
    public String title() {
        return "Approved within minutes";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        long seconds = app.alerts().quickApprovalMinutes() * 60L;
        List<Alert> alerts = new ArrayList<>();
        for (OversightQueries.ExpenseRow e : data.expenses()) {
            if (e.approvedBy() == null || e.tripId() != null || e.requestDate() == null || e.decisionDate() == null
                    || "TRANSFER".equals(e.category()) || "AGENT_FEE".equals(e.category())
                    || !("APPROVED".equals(e.status()) || "PAID".equals(e.status()))) {
                continue;
            }
            long took = Duration.between(e.requestDate(), e.decisionDate()).getSeconds();
            if (took >= 0 && took < seconds) {
                alerts.add(new Alert(code() + ":exp" + e.id(), code(), title(), e.clubId(), e.clubName(), Severity.LOW,
                        "Approved after " + Math.max(1, (took + 59) / 60) + " minute(s): " + e.description(),
                        "Requested by " + e.requesterName() + " at " + ViewDates.dateTime(e.requestDate()) + ", approved by "
                                + e.approverName() + " at " + ViewDates.dateTime(e.decisionDate()) + ".",
                        e.amount(), e.decisionDate().toLocalDate(), Alert.clubLink(e.clubId(), "expenses")));
            }
        }
        return alerts;
    }
}
