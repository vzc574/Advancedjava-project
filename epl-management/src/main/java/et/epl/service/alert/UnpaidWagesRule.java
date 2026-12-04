package et.epl.service.alert;

import et.epl.config.AppProperties;
import et.epl.repository.OversightQueries;
import et.epl.service.Money;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

/**
 * Rule 1: a player unpaid for 2+ months (app.alerts.unpaid-months). HIGH when the club has 3+ such players
 * (app.alerts.unpaid-high-players), otherwise MEDIUM. One alert per player.
 */
@Component
public class UnpaidWagesRule implements AlertRule {

    private final AppProperties app;

    public UnpaidWagesRule(AppProperties app) {
        this.app = app;
    }

    @Override
    public String code() {
        return "UNPAID_WAGES";
    }

    @Override
    public String title() {
        return "Players unpaid 2+ months";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        int months = app.alerts().unpaidMonths();
        List<OversightQueries.UnpaidRow> rows = data.unpaidPlayers(months);
        Map<Integer, Long> perClub = new HashMap<>();
        rows.forEach(r -> perClub.merge(r.clubId(), 1L, Long::sum));
        List<Alert> alerts = new ArrayList<>();
        for (OversightQueries.UnpaidRow r : rows) {
            long clubCount = perClub.get(r.clubId());
            Severity s = clubCount >= app.alerts().unpaidHighPlayers() ? Severity.HIGH : Severity.MEDIUM;
            alerts.add(new Alert(code() + ":club" + r.clubId() + ":player" + r.playerId(), code(), title(), r.clubId(),
                    r.clubName(), s, "Unpaid wages: " + r.playerName(),
                    r.monthsUnpaid() + " months unpaid, " + Money.format(r.amountOwed()) + " owed. " + clubCount
                            + " player(s) of the club are unpaid " + months + "+ months.",
                    r.amountOwed(), r.oldestMonth(), Alert.clubLink(r.clubId(), "wages")));
        }
        return alerts;
    }
}
