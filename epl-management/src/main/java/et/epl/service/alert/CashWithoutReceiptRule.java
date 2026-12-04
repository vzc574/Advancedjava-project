package et.epl.service.alert;

import et.epl.config.AppProperties;
import et.epl.repository.OversightQueries;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Rule 3: an APPROVED or PAID cash expense with no receipt (no file and no receipt number). MEDIUM.
 */
@Component
public class CashWithoutReceiptRule implements AlertRule {

    private final AppProperties app;

    public CashWithoutReceiptRule(AppProperties app) {
        this.app = app;
    }

    @Override
    public String code() {
        return "CASH_NO_RECEIPT";
    }

    @Override
    public String title() {
        return "Cash expense without a receipt";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (OversightQueries.ExpenseRow e : data.expenses()) {
            if ("CASH".equals(e.paymentMethod()) && !e.hasReceipt()
                    && ("APPROVED".equals(e.status()) || "PAID".equals(e.status()))) {
                alerts.add(new Alert(code() + ":exp" + e.id(), code(), title(), e.clubId(), e.clubName(), Severity.MEDIUM,
                        "Cash without receipt: " + e.description(),
                        e.category() + " paid in cash (" + e.status() + "), no receipt uploaded. Requested by "
                                + e.requesterName() + ".",
                        e.amount(), e.requestDate() == null ? null : e.requestDate().toLocalDate(),
                        Alert.clubLink(e.clubId(), "expenses")));
            }
        }
        return alerts;
    }
}
