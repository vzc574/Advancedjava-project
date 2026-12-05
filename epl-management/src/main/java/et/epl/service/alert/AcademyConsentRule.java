package et.epl.service.alert;

import et.epl.repository.AcademyQueries;
import et.epl.service.ViewDates;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage 17A: a youth player under 18 without guardian consent (on the session date) was selected for a session. HIGH.
 * AcademyService refuses such a selection; this rule catches data that got in another way. No child is named.
 */
@Component
public class AcademyConsentRule implements AlertRule {

    @Override
    public String code() {
        return "ACADEMY_NO_CONSENT";
    }

    @Override
    public String title() {
        return "Minor selected without guardian consent";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (AcademyQueries.ConsentMissing c : data.academyConsentMissing()) {
            alerts.add(new Alert(code() + ":s" + c.sessionId(), code(), title(), c.clubId(), c.clubName(), Severity.HIGH,
                    c.players() + " minor(s) without consent in a " + c.ageGroup() + " session",
                    "Session on " + ViewDates.date(c.sessionDate()) + ". Guardian consent is required before a minor is selected.",
                    null, c.sessionDate(), "/admin/academy"));
        }
        return alerts;
    }
}
