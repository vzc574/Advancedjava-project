package et.epl.service.alert;

import et.epl.repository.OversightQueries;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** The data the alert rules read. JdbcAlertData reads the database; tests give their own rows. */
public interface AlertData {

    LocalDate today();

    List<OversightQueries.UnpaidRow> unpaidPlayers(int minMonths);

    /** Not-rejected expenses of the current season. */
    List<OversightQueries.ExpenseRow> expenses();

    /** Budget categories of the current season with a planned amount. */
    List<BudgetLine> budgetLines();

    List<OversightQueries.TripRow> trips();

    List<OversightQueries.TransferRow> transfers();

    List<OversightQueries.CommercialRow> overduePayments(LocalDate dueBefore);

    List<OversightQueries.ReversalRow> reversals(LocalDate since);

    List<OversightQueries.LossRow> losses(LocalDate since);

    List<OversightQueries.Reconciliation> reconciliation();

    /** Stage 15A: ticket totals per fixture (no buyer data). Empty by default (tests of the older rules). */
    default List<et.epl.repository.TicketQueries.FixtureTickets> ticketFixtures() {
        return List.of();
    }

    /** Stage 15A: manual ticket payment confirmations of the last days. */
    default List<et.epl.repository.TicketQueries.Confirmation> ticketConfirmations() {
        return List.of();
    }

    /** Stage 16A: how often each MAIN referee had each club per season. */
    default List<et.epl.repository.RefereeQueries.MainWithClub> refereeMainWithClub() {
        return List.of();
    }

    /** Stage 16A: officials changed less than 24 hours before kick-off (recent matches). */
    default List<et.epl.repository.RefereeQueries.LateChange> refereeLateChanges() {
        return List.of();
    }

    /** Stage 16A: integrity reports still RECEIVED (id, category, date only). */
    default List<et.epl.repository.RefereeQueries.WaitingIntegrity> integrityWaiting() {
        return List.of();
    }

    /** Stage 16A: referee reports and match sheets of PLAYED matches. */
    default List<et.epl.repository.RefereeQueries.ReportVsSheet> refereeReports() {
        return List.of();
    }

    /** Stage 16A: unpaid fees of officials of PLAYED matches. */
    default List<et.epl.repository.RefereeQueries.UnpaidFee> refereeUnpaidFees() {
        return List.of();
    }

    /** Stage 16A: declined officials not replaced yet. */
    default List<et.epl.repository.RefereeQueries.OpenDecline> refereeOpenDeclines() {
        return List.of();
    }

    record BudgetLine(int clubId, String clubName, String season, String category, BigDecimal planned, BigDecimal actual) {
    }

    /** Stage 17A: age-fraud warnings nobody reviewed. Empty by default. */
    default List<et.epl.repository.AcademyQueries.FraudOpen> academyFraudOpen() {
        return List.of();
    }

    /** Stage 17A: sessions where a minor without guardian consent was present. Empty by default. */
    default List<et.epl.repository.AcademyQueries.ConsentMissing> academyConsentMissing() {
        return List.of();
    }

    /** Stage 17A: academy teams of the season without a session in the last 30 days. Empty by default. */
    default List<et.epl.repository.AcademyQueries.IdleTeam> academyIdleTeams() {
        return List.of();
    }
}
