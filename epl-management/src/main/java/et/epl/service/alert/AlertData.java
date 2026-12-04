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

    record BudgetLine(int clubId, String clubName, String season, String category, BigDecimal planned, BigDecimal actual) {
    }
}
