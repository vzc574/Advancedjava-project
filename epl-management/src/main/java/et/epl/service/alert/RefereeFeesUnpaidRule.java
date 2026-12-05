package et.epl.service.alert;

import et.epl.repository.RefereeQueries;
import et.epl.service.ViewDates;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Stage 16A: referee fees of matches played more than 30 days ago are still unpaid (one alert per match). MEDIUM. */
@Component
public class RefereeFeesUnpaidRule implements AlertRule {

    static final int DAYS = 30;

    @Override
    public String code() {
        return "REFEREE_FEES_UNPAID";
    }

    @Override
    public String title() {
        return "Referee fees unpaid";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        java.util.Map<Integer, List<RefereeQueries.UnpaidFee>> byFixture = new java.util.LinkedHashMap<>();
        for (RefereeQueries.UnpaidFee f : data.refereeUnpaidFees()) {
            if (f.matchDate().toLocalDate().isBefore(data.today().minusDays(DAYS))) {
                byFixture.computeIfAbsent(f.fixtureId(), k -> new ArrayList<>()).add(f);
            }
        }
        List<Alert> alerts = new ArrayList<>();
        for (List<RefereeQueries.UnpaidFee> fees : byFixture.values()) {
            RefereeQueries.UnpaidFee first = fees.get(0);
            BigDecimal total = fees.stream().map(RefereeQueries.UnpaidFee::fee).reduce(BigDecimal.ZERO, BigDecimal::add);
            List<String> names = fees.stream().map(f -> f.refereeName() + " (" + f.role() + ")").toList();
            alerts.add(new Alert(code() + ":fx" + first.fixtureId(), code(), title(), first.homeClubId(), first.homeClubName(),
                    Severity.MEDIUM, fees.size() + " official(s) not paid: " + first.match(),
                    "Played on " + ViewDates.date(first.matchDate().toLocalDate()) + ", more than " + DAYS + " days ago. Unpaid: "
                            + String.join(", ", names) + ".",
                    total, first.matchDate().toLocalDate(), "/fixtures?club=" + first.homeClubId()));
        }
        return alerts;
    }
}
