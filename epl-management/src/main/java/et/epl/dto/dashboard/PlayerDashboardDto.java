package et.epl.dto.dashboard;

import et.epl.dto.ClubMatch;
import et.epl.entity.enums.ComplaintStatus;
import et.epl.entity.enums.PlayerStatus;
import et.epl.entity.enums.Position;
import et.epl.entity.enums.WageStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Everything on /player/dashboard. Nullable parts: nextMatch, contract, latestComplaint. */
public record PlayerDashboardDto(
        Profile profile,
        ClubMatch nextMatch,
        ContractInfo contract,
        BigDecimal amountOwed,
        long monthsUnpaid,
        List<WageRow> lastPayments,
        ComplaintInfo latestComplaint,
        SeasonStats stats,
        long pendingOffers) {

    public record Profile(
            Integer id,
            String fullName,
            String photoUrl,
            Integer clubId,
            String clubName,
            Position position,
            Integer shirtNumber,
            PlayerStatus status,
            String injuryDescription,
            LocalDate expectedReturnDate,
            Integer suspensionMatchesLeft) {
    }

    /** daysLeft <= 90 is shown in red. */
    public record ContractInfo(LocalDate endDate, long daysLeft) {
        public boolean endingSoon() {
            return daysLeft <= 90;
        }
    }

    public record WageRow(LocalDate month, BigDecimal amountDue, BigDecimal amountPaid, LocalDate paymentDate,
                          WageStatus status) {
    }

    public record ComplaintInfo(LocalDateTime createdAt, String subject, ComplaintStatus status, String resolutionNote) {
    }

    /** Season numbers from player_match_stats; formRating from v_player_form (last 10 rated matches). */
    public record SeasonStats(
            String season,
            long appearances,
            long goals,
            long assists,
            long minutes,
            long yellowCards,
            long redCards,
            BigDecimal averageRating,
            BigDecimal formRating,
            long formMatches,
            long awards) {
    }
}
