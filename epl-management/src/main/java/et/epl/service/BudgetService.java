package et.epl.service;

import et.epl.dto.BudgetPlanForm;
import et.epl.entity.Budget;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.ExpenseStatus;
import et.epl.repository.BudgetRepository;
import et.epl.repository.ClubRepository;
import et.epl.repository.ExpenseRepository;
import et.epl.repository.GovernmentFundingRepository;
import et.epl.repository.IncomeRepository;
import et.epl.repository.PublicQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * director/budget: planned vs actual per expense category and season, forecast, and the "over budget" warning
 * used when approving expenses and trips. Actual = approved + paid expenses with a request date in the season.
 */
@Service
public class BudgetService {

    static final List<ExpenseStatus> SPENT = List.of(ExpenseStatus.APPROVED, ExpenseStatus.PAID);

    private final BudgetRepository budgetRepository;
    private final ExpenseRepository expenseRepository;
    private final GovernmentFundingRepository fundingRepository;
    private final IncomeRepository incomeRepository;
    private final ClubRepository clubRepository;
    private final PublicQueries publicQueries;
    private final AuditService auditService;
    private final SettingsService settings;
    private final Clock clock;

    public BudgetService(BudgetRepository budgetRepository, ExpenseRepository expenseRepository,
                         GovernmentFundingRepository fundingRepository, IncomeRepository incomeRepository,
                         ClubRepository clubRepository, PublicQueries publicQueries, AuditService auditService,
                         SettingsService settings, Clock clock) {
        this.budgetRepository = budgetRepository;
        this.expenseRepository = expenseRepository;
        this.fundingRepository = fundingRepository;
        this.incomeRepository = incomeRepository;
        this.clubRepository = clubRepository;
        this.publicQueries = publicQueries;
        this.auditService = auditService;
        this.settings = settings;
        this.clock = clock;
    }

    public record BudgetRow(ExpenseCategory category, BigDecimal planned, BigDecimal actual, BigDecimal difference,
                            BigDecimal percent, String colour, BigDecimal forecast) {
    }

    public record BudgetPage(String season, List<String> seasons, List<BudgetRow> rows, BigDecimal totalPlanned,
                             BigDecimal totalActual, BigDecimal totalForecast, BigDecimal totalPercent, String totalColour,
                             BigDecimal governmentFunding, BigDecimal incomeSoFar, BigDecimal expectedIncome,
                             int monthsElapsed, int monthsTotal, BigDecimal maxValue, boolean editable) {
    }

    public String seasonOrCurrent(String season) {
        return season != null && SettingsService.isSeason(season.trim()) ? season.trim() : settings.currentSeason();
    }

    @Transactional(readOnly = true)
    public BudgetPage page(Integer clubId, String seasonParam) {
        String season = seasonOrCurrent(seasonParam);
        LocalDate from = settings.startOf(season);
        LocalDate to = settings.endExclusiveOf(season);
        int total = monthsBetween(from, to);
        int elapsed = elapsedMonths(from, to, LocalDate.now(clock));

        Map<ExpenseCategory, BigDecimal> planned = new EnumMap<>(ExpenseCategory.class);
        for (Budget b : budgetRepository.findByClubIdAndSeason(clubId, season)) {
            try {
                planned.put(ExpenseCategory.valueOf(b.getCategory()), b.getPlannedAmount());
            } catch (IllegalArgumentException ignored) {
                // an old category name that is not an ExpenseCategory: not shown
            }
        }
        Map<ExpenseCategory, BigDecimal> actual = actualByCategory(clubId, from, to);

        List<BudgetRow> rows = new ArrayList<>();
        BigDecimal totalPlanned = BigDecimal.ZERO;
        BigDecimal totalActual = BigDecimal.ZERO;
        BigDecimal totalForecast = BigDecimal.ZERO;
        BigDecimal max = BigDecimal.ZERO;
        for (ExpenseCategory c : ExpenseCategory.values()) {
            BigDecimal p = planned.getOrDefault(c, BigDecimal.ZERO);
            BigDecimal a = actual.getOrDefault(c, BigDecimal.ZERO);
            BigDecimal percent = p.signum() > 0 ? BudgetUsage.percent(a, p) : (a.signum() > 0 ? null : BigDecimal.ZERO);
            BigDecimal f = forecast(a, elapsed, total);
            rows.add(new BudgetRow(c, p, a, p.subtract(a), percent, BudgetUsage.colour(percent), f));
            totalPlanned = totalPlanned.add(p);
            totalActual = totalActual.add(a);
            totalForecast = totalForecast.add(f);
            max = max.max(p).max(a);
        }
        BigDecimal gov = fundingRepository.sumByClubIdAndBudgetYear(clubId, season);
        BigDecimal income = incomeRepository.netForPeriod(clubId, from, to);
        BigDecimal totalPercent = BudgetUsage.percent(totalActual, totalPlanned);
        List<String> seasons = new ArrayList<>(publicQueries.seasons());
        if (!seasons.contains(settings.currentSeason())) {
            seasons.add(0, settings.currentSeason());
        }
        if (!seasons.contains(season)) {
            seasons.add(season);
        }
        return new BudgetPage(season, seasons, rows, totalPlanned, totalActual, totalForecast, totalPercent,
                BudgetUsage.colour(totalPercent), gov, income, gov.add(income), elapsed, total, max,
                !to.isBefore(LocalDate.now(clock)));
    }

    /** Changes one planned amount (insert or update); writes old and new value to the audit log. */
    @Transactional
    public void savePlanned(Integer clubId, Integer userId, BudgetPlanForm form, String ip) {
        String season = form.getSeason() == null ? "" : form.getSeason().trim();
        if (!SettingsService.isSeason(season)) {
            throw new BusinessRuleException(Msg.t("error.budget.chooseAValidSeason"));
        }
        if (!settings.endExclusiveOf(season).isAfter(LocalDate.now(clock))) {
            throw new BusinessRuleException(Msg.t("error.budget.theBudgetOfAFinished"));
        }
        Optional<Budget> existing = budgetRepository.findByClubIdAndSeasonAndCategory(clubId, season, form.getCategory().name());
        BigDecimal old = existing.map(Budget::getPlannedAmount).orElse(null);
        Budget b = existing.orElseGet(() -> {
            Budget nb = new Budget();
            nb.setClub(clubRepository.getReferenceById(clubId));
            nb.setSeason(season);
            nb.setCategory(form.getCategory().name());
            return nb;
        });
        b.setPlannedAmount(form.getPlannedAmount());
        budgetRepository.save(b);
        auditService.log(userId, existing.isPresent() ? AuditAction.UPDATE : AuditAction.CREATE, "budgets", b.getId(),
                old == null ? null : AuditJson.of("season", season, "category", form.getCategory(), "planned", old),
                AuditJson.of("season", season, "category", form.getCategory(), "planned", form.getPlannedAmount()), ip);
    }

    /**
     * Yellow warning text if spending "extra" more in this category puts the season above its planned budget,
     * else null. Used when approving an expense or a trip (the approval is never blocked by it).
     */
    @Transactional(readOnly = true)
    public String overBudgetWarning(Integer clubId, ExpenseCategory category, BigDecimal extra, LocalDate date) {
        String season = settings.seasonOf(date);
        Optional<Budget> budget = budgetRepository.findByClubIdAndSeasonAndCategory(clubId, season, category.name());
        if (budget.isEmpty()) {
            return null;
        }
        BigDecimal spent = expenseRepository.sumForBudget(clubId, category, SPENT,
                settings.startOf(season).atStartOfDay(), settings.endExclusiveOf(season).atStartOfDay());
        BigDecimal after = spent.add(extra);
        BigDecimal planned = budget.get().getPlannedAmount();
        if (after.compareTo(planned) > 0) {
            return "Budget warning: " + category + " spending for " + season + " would be " + Money.format(after)
                    + ", above the planned budget of " + Money.format(planned) + ".";
        }
        return null;
    }

    /** What is left of a category's budget in the season of a date (planned - approved - paid); null if no plan. */
    @Transactional(readOnly = true)
    public BigDecimal remaining(Integer clubId, ExpenseCategory category, LocalDate date) {
        String season = settings.seasonOf(date);
        return budgetRepository.findByClubIdAndSeasonAndCategory(clubId, season, category.name())
                .map(b -> b.getPlannedAmount().subtract(expenseRepository.sumForBudget(clubId, category, SPENT,
                        settings.startOf(season).atStartOfDay(), settings.endExclusiveOf(season).atStartOfDay())))
                .orElse(null);
    }

    /** One planned budget line of a club with what was spent on it (approved + paid). */
    public record ClubBudgetLine(Integer clubId, String clubName, ExpenseCategory category, BigDecimal planned, BigDecimal actual) {
    }

    /**
     * The planned budget lines of ALL clubs of a season with their actual spending, in two queries
     * (the alert rules used {@link #page} once per club: four queries per club).
     */
    @Transactional(readOnly = true)
    public List<ClubBudgetLine> plannedLinesAllClubs(String seasonParam) {
        String season = seasonOrCurrent(seasonParam);
        LocalDate from = settings.startOf(season);
        LocalDate to = settings.endExclusiveOf(season);
        Map<String, BigDecimal> actual = new java.util.HashMap<>();
        for (Object[] row : expenseRepository.sumByClubAndCategory(SPENT, from.atStartOfDay(), to.atStartOfDay())) {
            actual.put(row[0] + "/" + row[1], (BigDecimal) row[2]);
        }
        List<ClubBudgetLine> lines = new ArrayList<>();
        for (Budget b : budgetRepository.findBySeasonWithClub(season)) {
            ExpenseCategory c;
            try {
                c = ExpenseCategory.valueOf(b.getCategory());
            } catch (IllegalArgumentException ignored) {
                continue;   // an old category name: not shown on the budget page either
            }
            if (b.getPlannedAmount() != null && b.getPlannedAmount().signum() > 0) {
                lines.add(new ClubBudgetLine(b.getClub().getId(), b.getClub().getName(), c, b.getPlannedAmount(),
                        actual.getOrDefault(b.getClub().getId() + "/" + c, BigDecimal.ZERO)));
            }
        }
        lines.sort(java.util.Comparator.comparing(ClubBudgetLine::clubName).thenComparing(ClubBudgetLine::category));
        return lines;
    }

    private Map<ExpenseCategory, BigDecimal> actualByCategory(Integer clubId, LocalDate from, LocalDate to) {
        Map<ExpenseCategory, BigDecimal> map = new EnumMap<>(ExpenseCategory.class);
        for (Object[] row : expenseRepository.sumByCategory(clubId, SPENT, from.atStartOfDay(), to.atStartOfDay())) {
            map.put((ExpenseCategory) row[0], (BigDecimal) row[1]);
        }
        return map;
    }

    /** End-of-season forecast: actual + (actual / months elapsed) x months remaining. */
    static BigDecimal forecast(BigDecimal actual, int monthsElapsed, int monthsTotal) {
        if (monthsElapsed <= 0 || monthsElapsed >= monthsTotal) {
            return actual;
        }
        BigDecimal perMonth = actual.divide(BigDecimal.valueOf(monthsElapsed), 2, RoundingMode.HALF_UP);
        return actual.add(perMonth.multiply(BigDecimal.valueOf(monthsTotal - monthsElapsed)));
    }

    /** Whole months from 'from' to 'toExclusive' (Sep 1 - Jul 1 = 10). */
    static int monthsBetween(LocalDate from, LocalDate toExclusive) {
        return (int) Math.max(1, ChronoUnit.MONTHS.between(from, toExclusive));
    }

    /** Months of the season already started (the current month counts), between 0 and the season length. */
    static int elapsedMonths(LocalDate from, LocalDate toExclusive, LocalDate today) {
        if (today.isBefore(from)) {
            return 0;
        }
        int total = monthsBetween(from, toExclusive);
        if (!today.isBefore(toExclusive)) {
            return total;
        }
        return (int) Math.min(total, ChronoUnit.MONTHS.between(from.withDayOfMonth(1), today.withDayOfMonth(1)) + 1);
    }
}
