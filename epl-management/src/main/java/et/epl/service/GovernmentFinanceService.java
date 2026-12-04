package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.entity.Club;
import et.epl.entity.GovernmentFunding;
import et.epl.entity.Income;
import et.epl.repository.ClubRepository;
import et.epl.repository.GovernmentFundingRepository;
import et.epl.repository.IncomeRepository;
import et.epl.repository.OversightQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * government/club-finance/{id}: everything the government needs to check one club, READ ONLY.
 * Players unpaid 2+ months are shown by name; national IDs are never selected.
 */
@Service
public class GovernmentFinanceService {

    private final ClubRepository clubRepository;
    private final GovernmentFundingRepository fundingRepository;
    private final IncomeRepository incomeRepository;
    private final OversightQueries queries;
    private final BudgetService budgetService;
    private final AppProperties app;
    private final SettingsService settings;
    private final Clock clock;

    public GovernmentFinanceService(ClubRepository clubRepository, GovernmentFundingRepository fundingRepository,
                                    IncomeRepository incomeRepository, OversightQueries queries, BudgetService budgetService,
                                    AppProperties app, SettingsService settings, Clock clock) {
        this.clubRepository = clubRepository;
        this.fundingRepository = fundingRepository;
        this.incomeRepository = incomeRepository;
        this.queries = queries;
        this.budgetService = budgetService;
        this.app = app;
        this.settings = settings;
        this.clock = clock;
    }

    public record ClubFinancePage(Club club, String season, LocalDate seasonStart,
                                  List<GovernmentFunding> funding, BigDecimal fundingTotal,
                                  OversightQueries.Reconciliation reconciliation,
                                  List<Income> incomes, BigDecimal incomeNet, long reversals,
                                  List<OversightQueries.ExpenseRow> expenses, BigDecimal expenseTotal, long highRiskCount,
                                  OversightQueries.WageCompliance wages, List<OversightQueries.UnpaidRow> unpaid,
                                  BudgetService.BudgetPage budget,
                                  List<OversightQueries.ContractRow> contracts, List<OversightQueries.CommercialRow> overduePayments,
                                  List<OversightQueries.TripRow> trips, List<OversightQueries.TransferRow> transfers,
                                  List<OversightQueries.LossRow> losses, int lostQuantity,
                                  BigDecimal largeExpense, BigDecimal largeCash) {

        /** The high-risk badge: amount >= the large limit, or CASH >= the cash limit. */
        public boolean highRisk(OversightQueries.ExpenseRow e) {
            return isHighRisk(e, largeExpense, largeCash);
        }
    }

    public static boolean isHighRisk(OversightQueries.ExpenseRow e, BigDecimal large, BigDecimal cash) {
        return e.amount().compareTo(large) >= 0 || ("CASH".equals(e.paymentMethod()) && e.amount().compareTo(cash) >= 0);
    }

    @Transactional(readOnly = true)
    public ClubFinancePage page(Integer clubId) {
        Club club = clubRepository.findById(clubId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.governmentFinance.clubNotFound")));
        club.getName();
        String season = settings.currentSeason();
        LocalDate from = settings.startOf(season);
        LocalDate today = LocalDate.now(clock);
        BigDecimal large = app.risk().largeExpense();
        BigDecimal cash = app.risk().largeCash();

        List<GovernmentFunding> funding = fundingRepository.search(clubId, null);
        BigDecimal fundingTotal = funding.stream().map(GovernmentFunding::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Income> incomes = incomeRepository.findByClubIdOrderByDateDesc(clubId);
        BigDecimal incomeNet = BigDecimal.ZERO;
        long reversals = 0;
        for (Income i : incomes) {
            if (Boolean.TRUE.equals(i.getIsReversal())) {
                incomeNet = incomeNet.subtract(i.getAmount());
                reversals++;
            } else {
                incomeNet = incomeNet.add(i.getAmount());
            }
        }
        List<OversightQueries.ExpenseRow> expenses = queries.expenses(clubId, from);
        BigDecimal expenseTotal = expenses.stream().filter(e -> "APPROVED".equals(e.status()) || "PAID".equals(e.status()))
                .map(OversightQueries.ExpenseRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        long highRisk = expenses.stream().filter(e -> isHighRisk(e, large, cash)).count();
        List<OversightQueries.LossRow> losses = queries.losses(clubId, from);
        List<OversightQueries.Reconciliation> rec = queries.reconciliation(clubId);
        return new ClubFinancePage(club, season, from, funding, fundingTotal, rec.isEmpty() ? null : rec.get(0),
                incomes, incomeNet, reversals, expenses, expenseTotal, highRisk,
                queries.wageCompliance(clubId, today), queries.unpaidPlayers(clubId, 2),
                budgetService.page(clubId, season), queries.commercialContracts(clubId),
                queries.overduePayments(clubId, today), queries.trips(clubId), queries.transfers(clubId),
                losses, losses.stream().mapToInt(OversightQueries.LossRow::quantity).sum(), large, cash);
    }
}
