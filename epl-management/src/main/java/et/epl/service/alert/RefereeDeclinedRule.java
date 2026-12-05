package et.epl.service.alert;

import et.epl.repository.RefereeQueries;
import et.epl.service.ViewDates;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Stage 16A: an official declined an upcoming match and nobody replaced him yet. HIGH. */
@Component
public class RefereeDeclinedRule implements AlertRule {

    @Override
    public String code() {
        return "REFEREE_DECLINED";
    }

    @Override
    public String title() {
        return "Declined match official not replaced";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (RefereeQueries.OpenDecline d : data.refereeOpenDeclines()) {
            alerts.add(new Alert(code() + ":fx" + d.fixtureId() + ":" + d.role(), code(), title(), d.homeClubId(), d.homeClubName(),
                    Severity.HIGH, d.role() + " position open: " + d.match(),
                    d.refereeName() + " declined; kick-off " + ViewDates.dateTime(d.matchDate()) + ". The league admin must assign a replacement.",
                    null, d.matchDate().toLocalDate(), "/fixtures?club=" + d.homeClubId()));
        }
        return alerts;
    }
}
