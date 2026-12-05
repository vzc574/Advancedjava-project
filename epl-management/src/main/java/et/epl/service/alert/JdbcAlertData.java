package et.epl.service.alert;

import et.epl.service.SettingsService;
import et.epl.repository.OversightQueries;
import et.epl.service.BudgetService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Reads the alert data from the database. load() returns a snapshot that runs each query at most once
 * (several rules read the same expenses).
 */
@Component
public class JdbcAlertData {

    private final OversightQueries queries;
    private final et.epl.repository.TicketQueries ticketQueries;
    private final et.epl.repository.RefereeQueries refereeQueries;
    private final et.epl.repository.AcademyQueries academyQueries;
    private final BudgetService budgetService;
    private final SettingsService settings;
    private final Clock clock;

    public JdbcAlertData(OversightQueries queries, et.epl.repository.TicketQueries ticketQueries,
                         et.epl.repository.RefereeQueries refereeQueries, BudgetService budgetService,
                         SettingsService settings, Clock clock, et.epl.repository.AcademyQueries academyQueries) {
        this.academyQueries = academyQueries;
        this.queries = queries;
        this.ticketQueries = ticketQueries;
        this.refereeQueries = refereeQueries;
        this.budgetService = budgetService;
        this.settings = settings;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AlertData load() {
        LocalDate today = LocalDate.now(clock);
        String season = settings.currentSeason();
        Map<String, Object> memo = new HashMap<>();
        return new AlertData() {
            @SuppressWarnings("unchecked")
            private <T> T once(String key, Supplier<T> supplier) {
                return (T) memo.computeIfAbsent(key, k -> supplier.get());
            }

            @Override
            public LocalDate today() {
                return today;
            }

            @Override
            public List<OversightQueries.UnpaidRow> unpaidPlayers(int minMonths) {
                return once("unpaid" + minMonths, () -> queries.unpaidPlayers(null, minMonths));
            }

            @Override
            public List<OversightQueries.ExpenseRow> expenses() {
                return once("expenses", () -> queries.expenses(null, settings.startOf(season)));
            }

            @Override
            public List<BudgetLine> budgetLines() {
                return once("budget", () -> {
                    // all clubs in two queries (was BudgetService.page per club: four queries per club)
                    List<BudgetLine> lines = new ArrayList<>();
                    for (BudgetService.ClubBudgetLine l : budgetService.plannedLinesAllClubs(season)) {
                        lines.add(new BudgetLine(l.clubId(), l.clubName(), season, l.category().name(), l.planned(), l.actual()));
                    }
                    return lines;
                });
            }

            @Override
            public List<OversightQueries.TripRow> trips() {
                return once("trips", () -> queries.trips(null));
            }

            @Override
            public List<OversightQueries.TransferRow> transfers() {
                return once("transfers", () -> queries.transfers(null));
            }

            @Override
            public List<OversightQueries.CommercialRow> overduePayments(LocalDate dueBefore) {
                return once("overdue" + dueBefore, () -> queries.overduePayments(null, dueBefore));
            }

            @Override
            public List<OversightQueries.ReversalRow> reversals(LocalDate since) {
                return once("reversals" + since, () -> queries.reversals(null, since));
            }

            @Override
            public List<OversightQueries.LossRow> losses(LocalDate since) {
                return once("losses" + since, () -> queries.losses(null, since));
            }

            @Override
            public List<OversightQueries.Reconciliation> reconciliation() {
                return once("reconciliation", () -> queries.reconciliation(null));
            }

            @Override
            public List<et.epl.repository.TicketQueries.FixtureTickets> ticketFixtures() {
                return once("ticketFixtures", () -> ticketQueries.fixtures(null, null));
            }

            @Override
            public List<et.epl.repository.TicketQueries.Confirmation> ticketConfirmations() {
                return once("ticketConfirmations", () -> ticketQueries.manualConfirmations(today.minusDays(30)));
            }

            @Override
            public List<et.epl.repository.RefereeQueries.MainWithClub> refereeMainWithClub() {
                return once("refMain", refereeQueries::mainWithClub);
            }

            @Override
            public List<et.epl.repository.RefereeQueries.LateChange> refereeLateChanges() {
                return once("refLate", () -> refereeQueries.lateChanges(24, today.minusDays(60).atStartOfDay()));
            }

            @Override
            public List<et.epl.repository.RefereeQueries.WaitingIntegrity> integrityWaiting() {
                return once("integrityWaiting", refereeQueries::waitingIntegrity);
            }

            @Override
            public List<et.epl.repository.RefereeQueries.ReportVsSheet> refereeReports() {
                return once("refReports", refereeQueries::reportsVsSheets);
            }

            @Override
            public List<et.epl.repository.RefereeQueries.UnpaidFee> refereeUnpaidFees() {
                return once("refFees", refereeQueries::unpaidFees);
            }

            @Override
            public List<et.epl.repository.RefereeQueries.OpenDecline> refereeOpenDeclines() {
                return once("refDeclines", () -> refereeQueries.openDeclines(today.atStartOfDay()));
            }

            @Override
            public List<et.epl.repository.AcademyQueries.FraudOpen> academyFraudOpen() {
                return once("academyFraud", academyQueries::fraudOpen);
            }

            @Override
            public List<et.epl.repository.AcademyQueries.ConsentMissing> academyConsentMissing() {
                return once("academyConsent", academyQueries::consentMissing);
            }

            @Override
            public List<et.epl.repository.AcademyQueries.IdleTeam> academyIdleTeams() {
                return once("academyIdle", () -> academyQueries.idleTeams(season, today.minusDays(AcademyIdleTeamRule.DAYS)));
            }
        };
    }
}
