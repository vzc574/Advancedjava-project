package et.epl.service.alert;

import et.epl.config.AppProperties;
import et.epl.repository.OversightQueries;
import et.epl.service.Money;
import et.epl.service.ViewDates;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rule 4: 3+ expenses (app.alerts.split-min-count) of the same category by the same requester within 7 days
 * (app.alerts.split-window-days), each between 80% (app.alerts.split-min-percent) and 100% of the high-risk limit
 * (at least 80% of the limit and below the limit). Looks like one large purchase split to stay under the limit. HIGH.
 */
@Component
public class SplitPurchaseRule implements AlertRule {

    private final AppProperties app;

    public SplitPurchaseRule(AppProperties app) {
        this.app = app;
    }

    @Override
    public String code() {
        return "SPLIT_PURCHASE";
    }

    @Override
    public String title() {
        return "Possible split purchases";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        BigDecimal limit = app.risk().largeExpense();
        BigDecimal min = limit.multiply(BigDecimal.valueOf(app.alerts().splitMinPercent())).divide(BigDecimal.valueOf(100));
        Map<String, List<OversightQueries.ExpenseRow>> groups = new LinkedHashMap<>();
        for (OversightQueries.ExpenseRow e : data.expenses()) {
            if (e.requestDate() != null && e.amount().compareTo(min) >= 0 && e.amount().compareTo(limit) < 0) {
                groups.computeIfAbsent(e.clubId() + "|" + e.category() + "|" + e.requestedBy(), k -> new ArrayList<>()).add(e);
            }
        }
        List<Alert> alerts = new ArrayList<>();
        for (List<OversightQueries.ExpenseRow> group : groups.values()) {
            group.sort(Comparator.comparing(OversightQueries.ExpenseRow::requestDate).thenComparingInt(OversightQueries.ExpenseRow::id));
            alerts.addAll(clusters(group));
        }
        return alerts;
    }

    /** Groups of expenses (already sorted by time) that fit in one window; each group becomes one alert. */
    private List<Alert> clusters(List<OversightQueries.ExpenseRow> sorted) {
        List<Alert> alerts = new ArrayList<>();
        Duration window = Duration.ofDays(app.alerts().splitWindowDays());
        int i = 0;
        while (i < sorted.size()) {
            int j = i;
            while (j + 1 < sorted.size()
                    && Duration.between(sorted.get(i).requestDate(), sorted.get(j + 1).requestDate()).compareTo(window) <= 0) {
                j++;
            }
            int count = j - i + 1;
            if (count >= app.alerts().splitMinCount()) {
                List<OversightQueries.ExpenseRow> part = sorted.subList(i, j + 1);
                OversightQueries.ExpenseRow first = part.get(0);
                BigDecimal total = part.stream().map(OversightQueries.ExpenseRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
                StringBuilder ids = new StringBuilder();
                part.forEach(e -> ids.append(ids.isEmpty() ? "#" : ", #").append(e.id()));
                alerts.add(new Alert(code() + ":club" + first.clubId() + ":" + first.category() + ":user" + first.requestedBy()
                        + ":exp" + first.id(), code(), title(), first.clubId(), first.clubName(), Severity.HIGH,
                        count + " " + first.category() + " expenses just under the limit by " + first.requesterName(),
                        "Expenses " + ids + " between " + ViewDates.date(first.requestDate().toLocalDate()) + " and "
                                + ViewDates.date(part.get(count - 1).requestDate().toLocalDate()) + ", each "
                                + app.alerts().splitMinPercent() + "-100% of the " + Money.format(app.risk().largeExpense())
                                + " limit. Together " + Money.format(total) + ".",
                        total, first.requestDate().toLocalDate(), Alert.clubLink(first.clubId(), "expenses")));
                i = j + 1;
            } else {
                i++;
            }
        }
        return alerts;
    }
}
