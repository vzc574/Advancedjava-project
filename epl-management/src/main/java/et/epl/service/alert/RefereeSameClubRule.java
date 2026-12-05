package et.epl.service.alert;

import et.epl.repository.RefereeQueries;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Stage 16A: the same MAIN referee with the same club 3 or more times in one season. HIGH. */
@Component
public class RefereeSameClubRule implements AlertRule {

    static final int TIMES = 3;

    @Override
    public String code() {
        return "REFEREE_SAME_CLUB";
    }

    @Override
    public String title() {
        return "Same referee with the same club";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (RefereeQueries.MainWithClub m : data.refereeMainWithClub()) {
            if (m.matches() >= TIMES) {
                alerts.add(new Alert(code() + ":ref" + m.refereeId() + ":club" + m.clubId() + ":" + m.season(), code(), title(),
                        m.clubId(), m.clubName(), Severity.HIGH,
                        m.refereeName() + " is MAIN referee of " + m.clubName() + " " + m.matches() + " times",
                        "Season " + m.season() + ": " + m.matches() + " matches of " + m.clubName() + " with the same MAIN referee ("
                                + TIMES + " or more). Check the rotation of the referee assignments.",
                        null, null, "/fixtures?club=" + m.clubId()));
            }
        }
        return alerts;
    }
}
