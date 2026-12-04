package et.epl.service.alert;

import et.epl.config.AppProperties;
import et.epl.repository.OversightQueries;
import et.epl.service.Money;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Rule 7: a pending / approved transfer with fee 0 for a player under contract (HIGH), or an agent commission above
 * app.alerts.commission-percent (5%) of the fee (MEDIUM). The alert belongs to the buying club.
 */
@Component
public class TransferRule implements AlertRule {

    private final AppProperties app;

    public TransferRule(AppProperties app) {
        this.app = app;
    }

    @Override
    public String code() {
        return "TRANSFER";
    }

    @Override
    public String title() {
        return "Transfer: fee 0 or high agent commission";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        int pct = app.alerts().commissionPercent();
        List<Alert> alerts = new ArrayList<>();
        for (OversightQueries.TransferRow t : data.transfers()) {
            if (t.fee().signum() == 0 && t.fromClubId() != null) {
                alerts.add(new Alert(code() + "_ZERO_FEE:transfer" + t.id(), code(), title(), t.toClubId(), t.toClub(),
                        Severity.HIGH, "Free transfer of a contracted player: " + t.playerName(),
                        t.fromClub() + " to " + t.toClub() + " for ETB 0 (" + t.status() + "). Explanation: "
                                + (t.feeExplanation() == null ? "none" : t.feeExplanation()),
                        BigDecimal.ZERO, t.date(), Alert.clubLink(t.toClubId(), "transfers")));
            }
            if (t.fee().signum() > 0 && t.commission().multiply(BigDecimal.valueOf(100))
                    .compareTo(t.fee().multiply(BigDecimal.valueOf(pct))) > 0) {
                BigDecimal percent = t.commission().multiply(BigDecimal.valueOf(100)).divide(t.fee(), 1, RoundingMode.HALF_UP);
                alerts.add(new Alert(code() + "_COMMISSION:transfer" + t.id(), code(), title(), t.toClubId(), t.toClub(),
                        Severity.MEDIUM, "Agent commission " + percent + "% on " + t.playerName(),
                        "Fee " + Money.format(t.fee()) + ", commission " + Money.format(t.commission()) + " to "
                                + (t.agentName() == null ? "an agent" : t.agentName()) + " (above " + pct + "%).",
                        t.commission(), t.date(), Alert.clubLink(t.toClubId(), "transfers")));
            }
        }
        return alerts;
    }
}
