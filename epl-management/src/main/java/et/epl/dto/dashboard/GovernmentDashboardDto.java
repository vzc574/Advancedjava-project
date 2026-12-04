package et.epl.dto.dashboard;

import et.epl.service.RiskCalculator.RiskAssessment;

import java.math.BigDecimal;
import java.util.List;

/** Everything on /government/dashboard (read-only, whole league, current season). */
public record GovernmentDashboardDto(
        String season,
        Totals totals,
        List<ClubRow> clubs,
        long red,
        long yellow,
        long green) {

    public record Totals(BigDecimal governmentFunding, BigDecimal totalIncome, BigDecimal totalExpenses,
                         BigDecimal unpaidWages) {
    }

    /** The numbers of one club, all calculated in MySQL. */
    public record ClubFigures(
            Integer clubId,
            String clubName,
            BigDecimal governmentFunding,
            BigDecimal totalIncome,
            BigDecimal totalExpenses,
            BigDecimal unpaidWages,
            long playersUnpaid2Plus,
            long pendingApprovals,
            long highRiskExpenses,
            long rejectedExpenses,
            long openComplaints) {
    }

    /** spentPercent = expenses / government funding * 100 (null when the club got no funding). */
    public record ClubRow(ClubFigures figures, BigDecimal balance, BigDecimal spentPercent, RiskAssessment risk) {
    }
}
