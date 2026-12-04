package et.epl.service.alert;

import et.epl.config.AppProperties;
import et.epl.repository.OversightQueries;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rule 10: more than app.alerts.inventory-lost-quantity (10) items recorded as LOST in app.alerts.inventory-window-days
 * (30) for one club. Inventory items have no unit price, so the limit is a quantity. MEDIUM.
 */
@Component
public class InventoryLossRule implements AlertRule {

    private final AppProperties app;

    public InventoryLossRule(AppProperties app) {
        this.app = app;
    }

    @Override
    public String code() {
        return "INVENTORY_LOSS";
    }

    @Override
    public String title() {
        return "Inventory losses";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        Map<Integer, List<OversightQueries.LossRow>> perClub = new LinkedHashMap<>();
        for (OversightQueries.LossRow r : data.losses(data.today().minusDays(app.alerts().inventoryWindowDays()))) {
            perClub.computeIfAbsent(r.clubId(), k -> new ArrayList<>()).add(r);
        }
        List<Alert> alerts = new ArrayList<>();
        for (List<OversightQueries.LossRow> rows : perClub.values()) {
            int quantity = rows.stream().mapToInt(OversightQueries.LossRow::quantity).sum();
            if (quantity > app.alerts().inventoryLostQuantity()) {
                OversightQueries.LossRow newest = rows.stream().max(Comparator.comparingInt(OversightQueries.LossRow::movementId)).orElseThrow();
                StringBuilder items = new StringBuilder();
                rows.forEach(r -> items.append(items.isEmpty() ? "" : ", ").append(r.quantity()).append(" x ").append(r.itemName()));
                alerts.add(new Alert(code() + ":club" + newest.clubId() + ":mov" + newest.movementId(), code(), title(),
                        newest.clubId(), newest.clubName(), Severity.MEDIUM, quantity + " items lost in "
                                + app.alerts().inventoryWindowDays() + " days",
                        "Lost: " + items + ".", null, newest.date() == null ? null : newest.date().toLocalDate(),
                        Alert.clubLink(newest.clubId(), "inventory")));
            }
        }
        return alerts;
    }
}
