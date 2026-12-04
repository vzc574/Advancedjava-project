package et.epl.service.alert;

import et.epl.config.AppProperties;
import et.epl.repository.OversightQueries;
import et.epl.service.Money;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rule 9: more than app.alerts.reversal-max (3) income reversals in app.alerts.reversal-window-days (30) for one club.
 * MEDIUM. The key contains the newest reversal, so a new reversal makes a new alert.
 */
@Component
public class IncomeReversalRule implements AlertRule {

    private final AppProperties app;

    public IncomeReversalRule(AppProperties app) {
        this.app = app;
    }

    @Override
    public String code() {
        return "INCOME_REVERSALS";
    }

    @Override
    public String title() {
        return "Many income reversals";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        Map<Integer, List<OversightQueries.ReversalRow>> perClub = new LinkedHashMap<>();
        for (OversightQueries.ReversalRow r : data.reversals(data.today().minusDays(app.alerts().reversalWindowDays()))) {
            perClub.computeIfAbsent(r.clubId(), k -> new ArrayList<>()).add(r);
        }
        List<Alert> alerts = new ArrayList<>();
        for (List<OversightQueries.ReversalRow> rows : perClub.values()) {
            if (rows.size() > app.alerts().reversalMax()) {
                OversightQueries.ReversalRow newest = rows.stream().max(Comparator.comparingInt(OversightQueries.ReversalRow::incomeId)).orElseThrow();
                BigDecimal total = rows.stream().map(OversightQueries.ReversalRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
                alerts.add(new Alert(code() + ":club" + newest.clubId() + ":rev" + newest.incomeId(), code(), title(),
                        newest.clubId(), newest.clubName(), Severity.MEDIUM, rows.size() + " income reversals in "
                                + app.alerts().reversalWindowDays() + " days",
                        "Reversed income in total " + Money.format(total) + " (more than " + app.alerts().reversalMax() + ").",
                        total, newest.date(), Alert.clubLink(newest.clubId(), "incomes")));
            }
        }
        return alerts;
    }
}
