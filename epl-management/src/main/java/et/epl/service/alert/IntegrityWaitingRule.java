package et.epl.service.alert;

import et.epl.repository.RefereeQueries;
import et.epl.service.ViewDates;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage 16A: an integrity report has been RECEIVED for more than 7 days without action. HIGH.
 * Shows only the number, category and date: never the description or the reporter.
 */
@Component
public class IntegrityWaitingRule implements AlertRule {

    static final int DAYS = 7;

    @Override
    public String code() {
        return "INTEGRITY_NO_ACTION";
    }

    @Override
    public String title() {
        return "Integrity report without action";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (RefereeQueries.WaitingIntegrity w : data.integrityWaiting()) {
            if (w.createdAt().toLocalDate().isBefore(data.today().minusDays(DAYS))) {
                alerts.add(new Alert(code() + ":r" + w.id(), code(), title(), null, null, Severity.HIGH,
                        "Integrity report #" + w.id() + " (" + w.category() + ") not handled",
                        "Received on " + ViewDates.date(w.createdAt().toLocalDate()) + ", still RECEIVED after " + DAYS + " days.",
                        null, w.createdAt().toLocalDate(), "/government/integrity"));
            }
        }
        return alerts;
    }
}
