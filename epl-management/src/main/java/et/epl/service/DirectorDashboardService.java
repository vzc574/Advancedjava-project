package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.dto.NamedAmount;
import et.epl.dto.dashboard.DirectorDashboardDto;
import et.epl.repository.ClubRepository;
import et.epl.repository.DashboardQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** /director/dashboard: the finances of the director's own club for the current season. */
@Service
@Transactional(readOnly = true)
public class DirectorDashboardService {


    private final DashboardQueries queries;
    private final ClubRepository clubRepository;
    private final AppProperties app;
    private final SettingsService settings;
    private final Clock clock;
    private final et.epl.repository.TripRepository tripRepository;
    private final et.epl.repository.TransferQueries transferQueries;
    private final et.epl.repository.TransferRepository transferRepository;

    public DirectorDashboardService(DashboardQueries queries, ClubRepository clubRepository, AppProperties app, SettingsService settings, Clock clock,
                                    et.epl.repository.TripRepository tripRepository,
                                    et.epl.repository.TransferQueries transferQueries,
                                    et.epl.repository.TransferRepository transferRepository) {
        this.queries = queries;
        this.clubRepository = clubRepository;
        this.app = app;
        this.settings = settings;
        this.clock = clock;
        this.tripRepository = tripRepository;
        this.transferQueries = transferQueries;
        this.transferRepository = transferRepository;
    }

    public DirectorDashboardDto build(Integer clubId) {
        String season = settings.currentSeason();
        LocalDate from = settings.startOf(season);
        LocalDate to = settings.endExclusiveOf(season);
        LocalDate today = LocalDate.now(clock);

        DirectorDashboardDto.Cards cards = queries.directorCards(clubId, season, from, to,
                app.risk().largeExpense(), app.risk().largeCash());

        List<DirectorDashboardDto.BudgetLine> budget = new ArrayList<>();
        for (Object[] row : queries.budgetUsage(clubId, season, from, to)) {
            BigDecimal planned = (BigDecimal) row[1];
            BigDecimal used = (BigDecimal) row[2];
            BigDecimal percent = BudgetUsage.percent(used, planned);
            budget.add(new DirectorDashboardDto.BudgetLine((String) row[0], planned, used, percent, BudgetUsage.colour(percent)));
        }

        // last 6 months including this one; months without money get 0
        YearMonth first = YearMonth.now(clock).minusMonths(5);
        Map<String, BigDecimal> income = queries.incomeByMonth(clubId, first.atDay(1));
        Map<String, BigDecimal> spent = queries.expensesByMonth(clubId, first.atDay(1));
        List<DirectorDashboardDto.MonthBar> months = new ArrayList<>();
        BigDecimal monthMax = BigDecimal.ZERO;
        for (int i = 0; i < 6; i++) {
            YearMonth ym = first.plusMonths(i);
            BigDecimal in = income.getOrDefault(ym.toString(), BigDecimal.ZERO);
            BigDecimal out = spent.getOrDefault(ym.toString(), BigDecimal.ZERO);
            months.add(new DirectorDashboardDto.MonthBar(et.epl.config.ViewFormat.monthYear(ym, false), in, out));
            monthMax = monthMax.max(in).max(out);
        }

        List<NamedAmount> sources = queries.incomeBySource(clubId, from, to);
        BigDecimal sourceMax = sources.stream().map(NamedAmount::amount).reduce(BigDecimal.ZERO, BigDecimal::max);

        return new DirectorDashboardDto(
                clubRepository.findById(clubId).map(c -> c.getName()).orElse("-"),
                season, cards, budget, months, monthMax, sources, sourceMax,
                queries.contractsEnding(clubId, today, 90, true),
                queries.overdueSponsorPayments(clubId, today),
                queries.clubAudit(clubId, 10),
                tripRepository.countByClubIdAndStatus(clubId, et.epl.entity.enums.TripStatus.PENDING),
                tripRepository.countOverBudget(clubId, et.epl.entity.enums.TripStatus.COMPLETED,
                        app.trip().overBudgetPercent(), from, to),
                transferQueries.openBids(clubId), transferQueries.leadingBids(clubId),
                transferRepository.countWaitingForClub(clubId));
    }
}
