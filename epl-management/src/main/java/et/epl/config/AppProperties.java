package et.epl.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * The "app.*" settings of application.properties in one typed object.
 * Inject it anywhere: {@code private final AppProperties app;} then app.risk().largeCash() ...
 * The SEASON is read from SettingsService (system_settings); app.current-season / season-start / season-end are only
 * the values written on the very first start.
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @NotBlank @Pattern(regexp = "\\d{4}/\\d{2}") String currentSeason,
        @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate seasonStart,
        @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate seasonEnd,
        @NotNull ZoneId timezone,
        @NotNull @Valid Risk risk,
        @NotNull @Valid Tv tv,
        @NotNull @Valid PerDiem perDiem,
        @NotNull @Valid Trip trip,
        @NotNull @Valid Market market,
        @NotNull Integer systemUserId,
        @NotNull @Valid Match match,
        @NotNull @Valid Discipline discipline,
        @NotNull @Valid Licence licence,
        @NotNull @Valid Alerts alerts) {

    /** Limits for the "high risk" expense flag and the club risk level (see RiskCalculator). */
    public record Risk(
            @NotNull BigDecimal largeExpense,
            @NotNull BigDecimal largeCash,
            int redUnpaidPlayers,
            int redHighRiskExpenses,
            int redSpentPercent,
            int redOpenComplaints,
            int yellowUnpaidPlayers,
            int yellowHighRiskExpenses,
            int yellowSpentPercent,
            int redHighAlerts,
            int yellowHighAlerts) {
    }

    /**
     * Match sheet (Stage 11): substitutes allowed per club, how many days after entry a result may still be edited,
     * the latest goal / card minute (stoppage time included).
     */
    public record Match(int maxSubstitutes, int editDays, int maxMinute) {
    }

    /**
     * Suspension rules (see SuspensionCalculator): every N-th yellow card of a season gives a ban, a direct red card
     * and a second yellow card in one match also give a ban (number of matches).
     */
    public record Discipline(int yellowsPerBan, int yellowBanMatches, int redCardBan, int secondYellowBan) {
    }

    /**
     * Automatic licence checks: minimum players with an ACTIVE contract, complaints unresolved longer than
     * complaintDays, HIGH government alerts not reviewed within alertOverdueDays.
     */
    public record Licence(int minPlayers, int complaintDays, int alertOverdueDays) {
    }

    /** Limits of the government alert rules (AlertService, one class per rule). */
    public record Alerts(int unpaidMonths, int unpaidHighPlayers,
                         int splitMinCount, int splitWindowDays, int splitMinPercent,
                         int commissionPercent, int overdueDays,
                         int reversalMax, int reversalWindowDays,
                         int inventoryLostQuantity, int inventoryWindowDays,
                         int quickApprovalMinutes) {
    }

    /** League TV money: equal part + performance part (by league position). The two must add up to 100. */
    public record Tv(int equalSharePercent, int performanceSharePercent) {
    }

    /** Daily allowance on away trips (ETB per person per day). */
    public record PerDiem(@NotNull BigDecimal player, @NotNull BigDecimal staff) {
    }

    /** A completed trip is "over budget" when the actual total is more than this % above the planned total. */
    public record Trip(int overBudgetPercent) {
    }

    /**
     * Transfer market (Stage 10).
     * defaultMinIncrement: smallest raise between two bids (ETB) when the seller does not choose one;
     * antiSnipingMinutes / extendMinutes: a bid in the last N minutes moves the end time M minutes later;
     * maxListingDays: longest auction; maxCommissionPercent: agent commission limit (% of the fee);
     * warnCommissionPercent: the admin sees a warning above this %; autoCloseEnabled: run AuctionCloseScheduler.
     */
    public record Market(@NotNull BigDecimal defaultMinIncrement, int antiSnipingMinutes, int extendMinutes,
                         int maxListingDays, int maxCommissionPercent, int warnCommissionPercent,
                         boolean autoCloseEnabled) {
    }
}
