package et.epl.dto.publicpages;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The public /transparency page: CLUB TOTALS ONLY. On purpose there is no field for a player, a wage of a
 * person, a national id, a user name, a receipt or an audit entry.
 */
public record TransparencyDto(String season, LocalDateTime generatedAt, Totals totals, List<ClubLine> clubs) {

    public record Totals(BigDecimal governmentFunding, BigDecimal totalIncome, BigDecimal totalExpenses,
                         BigDecimal wagesPaid, BigDecimal unpaidWages) {
    }

    /**
     * One club. Income = normal incomes minus reversals. Expenses = approved + paid.
     * wagesOnTimePercent = share of the wage months already over that were paid in full on time (null if none).
     */
    public record ClubLine(
            Integer clubId,
            String clubName,
            String licenceStatus,
            BigDecimal governmentFunding,
            BigDecimal totalIncome,
            BigDecimal incomeTickets,
            BigDecimal incomeSponsors,
            BigDecimal incomeTv,
            BigDecimal incomeOther,
            BigDecimal expenseWages,
            BigDecimal expenseTravel,
            BigDecimal expenseHotel,
            BigDecimal expenseTransport,
            BigDecimal expenseEquipment,
            BigDecimal expenseOther,
            BigDecimal totalExpenses,
            BigDecimal balance,
            BigDecimal wagesOnTimePercent,
            BigDecimal wagesPaid,
            BigDecimal unpaidWages) {
    }
}
