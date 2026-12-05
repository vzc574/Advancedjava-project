package et.epl.service.alert;

import et.epl.repository.AcademyQueries;
import et.epl.service.ViewDates;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Stage 17A: an academy team of the current season without any session in the last 30 days. MEDIUM. */
@Component
public class AcademyIdleTeamRule implements AlertRule {

    static final int DAYS = 30;

    @Override
    public String code() {
        return "ACADEMY_IDLE_TEAM";
    }

    @Override
    public String title() {
        return "Academy team without sessions";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (AcademyQueries.IdleTeam t : data.academyIdleTeams()) {
            alerts.add(new Alert(code() + ":t" + t.teamId(), code(), title(), t.clubId(), t.clubName(), Severity.MEDIUM,
                    t.ageGroup() + " team: no training or match in " + DAYS + " days",
                    t.lastSession() == null ? "No session recorded yet." : "Last session: " + ViewDates.date(t.lastSession()) + ".",
                    null, t.lastSession() == null ? data.today() : t.lastSession(), "/admin/academy"));
        }
        return alerts;
    }
}
