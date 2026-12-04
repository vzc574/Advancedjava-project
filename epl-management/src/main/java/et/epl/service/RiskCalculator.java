package et.epl.service;

import et.epl.config.AppProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * The risk level of a club on the government dashboard. Limits come from application.properties (app.risk.*).
 * <pre>
 * RED    if ANY: players unpaid 2+ months >= 3, high-risk expenses >= 3, spent > 100% of funding, open complaints >= 3
 * YELLOW if ANY: players unpaid 2+ months >= 1, high-risk expenses >= 1, spent > 80% of funding
 * GREEN  otherwise
 * </pre>
 * Every rule that matched is returned as a reason (shown under the badge).
 */
@Component
public class RiskCalculator {

    public enum RiskLevel { RED, YELLOW, GREEN }

    /** level + the reasons that caused it (empty for GREEN). */
    public record RiskAssessment(RiskLevel level, List<String> reasons) {
        public String reasonsText() {
            return reasons.isEmpty() ? "No warning signs" : String.join("; ", reasons);
        }
    }

    /** What the rules look at. spentPercent is null when the club received no government funding. */
    /** unreviewedHighAlerts (Stage 11): HIGH government alerts of the club not yet marked as reviewed. */
    public record RiskInput(long playersUnpaid2Plus, long highRiskExpenses, BigDecimal spentPercent, long openComplaints,
                            long unreviewedHighAlerts) {

        /** Without alerts (as before Stage 11). */
        public RiskInput(long playersUnpaid2Plus, long highRiskExpenses, BigDecimal spentPercent, long openComplaints) {
            this(playersUnpaid2Plus, highRiskExpenses, spentPercent, openComplaints, 0);
        }
    }

    private final AppProperties.Risk limits;

    @Autowired
    public RiskCalculator(AppProperties app) {
        this(app.risk());
    }

    public RiskCalculator(AppProperties.Risk limits) {
        this.limits = limits;
    }

    public RiskAssessment assess(RiskInput in) {
        List<String> red = new ArrayList<>();
        if (in.playersUnpaid2Plus() >= limits.redUnpaidPlayers()) {
            red.add(in.playersUnpaid2Plus() + " players unpaid for 2+ months");
        }
        if (in.highRiskExpenses() >= limits.redHighRiskExpenses()) {
            red.add(in.highRiskExpenses() + " high-risk expenses");
        }
        if (in.spentPercent() != null && in.spentPercent().compareTo(BigDecimal.valueOf(limits.redSpentPercent())) > 0) {
            red.add("spent " + whole(in.spentPercent()) + "% of government funding");
        }
        if (in.openComplaints() >= limits.redOpenComplaints()) {
            red.add(in.openComplaints() + " open player complaints");
        }
        if (in.unreviewedHighAlerts() >= limits.redHighAlerts()) {
            red.add(in.unreviewedHighAlerts() + " unreviewed HIGH alerts");
        }
        if (!red.isEmpty()) {
            return new RiskAssessment(RiskLevel.RED, List.copyOf(red));
        }

        List<String> yellow = new ArrayList<>();
        if (in.playersUnpaid2Plus() >= limits.yellowUnpaidPlayers()) {
            yellow.add(in.playersUnpaid2Plus() + (in.playersUnpaid2Plus() == 1 ? " player" : " players") + " unpaid for 2+ months");
        }
        if (in.highRiskExpenses() >= limits.yellowHighRiskExpenses()) {
            yellow.add(in.highRiskExpenses() + (in.highRiskExpenses() == 1 ? " high-risk expense" : " high-risk expenses"));
        }
        if (in.spentPercent() != null && in.spentPercent().compareTo(BigDecimal.valueOf(limits.yellowSpentPercent())) > 0) {
            yellow.add("spent " + whole(in.spentPercent()) + "% of government funding");
        }
        if (in.unreviewedHighAlerts() >= limits.yellowHighAlerts()) {
            yellow.add(in.unreviewedHighAlerts() + (in.unreviewedHighAlerts() == 1 ? " unreviewed HIGH alert" : " unreviewed HIGH alerts"));
        }
        if (!yellow.isEmpty()) {
            return new RiskAssessment(RiskLevel.YELLOW, List.copyOf(yellow));
        }
        return new RiskAssessment(RiskLevel.GREEN, List.of());
    }

    private static String whole(BigDecimal value) {
        return value.setScale(0, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}
