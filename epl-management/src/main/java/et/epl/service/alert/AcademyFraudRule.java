package et.epl.service.alert;

import et.epl.repository.AcademyQueries;
import et.epl.service.ViewDates;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Stage 17A: an age-fraud warning (same name, different date of birth) not reviewed by the league admin. HIGH. */
@Component
public class AcademyFraudRule implements AlertRule {

    @Override
    public String code() {
        return "ACADEMY_AGE_FRAUD";
    }

    @Override
    public String title() {
        return "Possible age fraud not reviewed";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (AcademyQueries.FraudOpen f : data.academyFraudOpen()) {
            alerts.add(new Alert(code() + ":w" + f.warningId(), code(), title(), f.clubId(), f.clubName(), Severity.HIGH,
                    "Youth registration with a name already known under another date of birth",
                    "Raised on " + ViewDates.date(f.createdAt().toLocalDate()) + ". The league admin must review it on admin/academy.",
                    null, f.createdAt().toLocalDate(), "/admin/academy#fraud"));
        }
        return alerts;
    }
}
