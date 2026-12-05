package et.epl.service.alert;

import et.epl.repository.RefereeQueries;
import et.epl.service.ViewDates;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Stage 16A: a match official was changed less than 24 hours before kick-off. MEDIUM. */
@Component
public class RefereeLateChangeRule implements AlertRule {

    @Override
    public String code() {
        return "REFEREE_LATE_CHANGE";
    }

    @Override
    public String title() {
        return "Match official changed shortly before kick-off";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (RefereeQueries.LateChange c : data.refereeLateChanges()) {
            long hours = Duration.between(c.assignedAt(), c.matchDate()).toHours();
            alerts.add(new Alert(code() + ":a" + c.assignmentId(), code(), title(), c.homeClubId(), c.homeClubName(), Severity.MEDIUM,
                    c.role() + " official changed " + hours + " h before kick-off: " + c.match(),
                    c.refereeName() + " was assigned as " + c.role() + " on " + ViewDates.dateTime(c.assignedAt())
                            + ", kick-off " + ViewDates.dateTime(c.matchDate()) + ".",
                    null, c.matchDate().toLocalDate(), "/fixtures?club=" + c.homeClubId()));
        }
        return alerts;
    }
}
