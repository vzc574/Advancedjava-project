package et.epl.service.alert;

import et.epl.config.AppProperties;
import et.epl.repository.OversightQueries;
import et.epl.service.Money;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import java.math.BigDecimal;

/**
 * Rule 6: an approved / completed trip where a selected hotel or transport quote was not the cheapest (LOW, the
 * justification is shown), or whose actual total is more than app.trip.over-budget-percent (10%) above the plan (MEDIUM).
 */
@Component
public class TripRule implements AlertRule {

    private final AppProperties app;

    public TripRule(AppProperties app) {
        this.app = app;
    }

    @Override
    public String code() {
        return "TRIP";
    }

    @Override
    public String title() {
        return "Trip: not the cheapest quote or over budget";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        int pct = app.trip().overBudgetPercent();
        List<Alert> alerts = new ArrayList<>();
        for (OversightQueries.TripRow t : data.trips()) {
            if (t.notCheapest()) {
                String which = t.hotelNotCheapest() && t.transportNotCheapest() ? "hotel and transport"
                        : t.hotelNotCheapest() ? "hotel" : "transport";
                alerts.add(new Alert(code() + "_NOT_CHEAPEST:trip" + t.id(), code(), title(), t.clubId(), t.clubName(), Severity.LOW,
                        "Trip to " + t.destination() + ": " + which + " quote not the cheapest",
                        "Justification: " + (t.justification() == null ? "none" : t.justification()),
                        t.plannedTotal(), t.departureDate(), Alert.clubLink(t.clubId(), "trips")));
            }
            if (t.actualTotal() != null && t.plannedTotal() != null && t.plannedTotal().signum() > 0) {
                BigDecimal limit = t.plannedTotal().multiply(BigDecimal.valueOf(100 + pct)).divide(BigDecimal.valueOf(100));
                if (t.actualTotal().compareTo(limit) > 0) {
                    alerts.add(new Alert(code() + "_OVER_BUDGET:trip" + t.id(), code(), title(), t.clubId(), t.clubName(),
                            Severity.MEDIUM, "Trip to " + t.destination() + " over budget",
                            "Planned " + Money.format(t.plannedTotal()) + ", actual " + Money.format(t.actualTotal())
                                    + " (more than " + pct + "% above the plan).",
                            t.actualTotal().subtract(t.plannedTotal()), t.departureDate(), Alert.clubLink(t.clubId(), "trips")));
                }
            }
        }
        return alerts;
    }
}
