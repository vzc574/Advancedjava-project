package et.epl.dto.dashboard;

import et.epl.dto.AuditRow;
import et.epl.dto.ContractEnding;
import et.epl.dto.NamedAmount;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Everything on /director/dashboard (one club, current season). */
public record DirectorDashboardDto(
        String clubName,
        String season,
        Cards cards,
        List<BudgetLine> budget,
        List<MonthBar> months,
        BigDecimal monthMax,
        List<NamedAmount> incomeBySource,
        BigDecimal sourceMax,
        List<ContractEnding> contractsEnding,
        List<OverduePayment> overduePayments,
        List<AuditRow> audit,
        long pendingTrips,
        long tripsOverBudget,
        long openBids,
        long leadingBids,
        long transfersWaiting) {

    public record Cards(
            BigDecimal governmentFunding,
            BigDecimal totalIncome,
            BigDecimal totalExpenses,
            BigDecimal balance,
            long pendingApprovals,
            BigDecimal unpaidWages,
            long unpaidPlayers,
            long highRiskExpenses) {
    }

    /** colour: green (up to 80%), yellow (over 80%), red (over 100%) - see BudgetUsage. */
    public record BudgetLine(String category, BigDecimal planned, BigDecimal used, BigDecimal percent, String colour) {
    }

    /** label e.g. "Nov 2026". */
    public record MonthBar(String label, BigDecimal income, BigDecimal expenses) {
    }

    public record OverduePayment(String sponsorName, String type, BigDecimal amount, LocalDate dueDate, long daysOverdue) {
    }
}
