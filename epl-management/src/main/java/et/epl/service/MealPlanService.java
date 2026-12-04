package et.epl.service;

import et.epl.dto.ExpenseRequestForm;
import et.epl.dto.MealWeekForm;
import et.epl.entity.Expense;
import et.epl.entity.MealPlan;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.ExpenseStatus;
import et.epl.entity.enums.MealDay;
import et.epl.entity.enums.PaymentMethod;
import et.epl.entity.enums.PlayerStatus;
import et.epl.repository.ClubRepository;
import et.epl.repository.ExpenseRepository;
import et.epl.repository.MealPlanRepository;
import et.epl.repository.PlayerRepository;
import et.epl.security.UserPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

/**
 * Weekly meal plan (MON-SUN) and the food budget request.
 * Weekly food cost = sum of the cost per player of the 7 days x number of ACTIVE + INJURED players.
 * Past weeks cannot be edited. The food budget of a week can be requested once (unless it was rejected).
 */
@Service
public class MealPlanService {

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final EnumSet<PlayerStatus> FED = EnumSet.of(PlayerStatus.ACTIVE, PlayerStatus.INJURED);

    private final MealPlanRepository mealPlanRepository;
    private final PlayerRepository playerRepository;
    private final ClubRepository clubRepository;
    private final ExpenseRepository expenseRepository;
    private final ExpenseService expenseService;
    private final BudgetService budgetService;
    private final AuditService auditService;
    private final Clock clock;

    public MealPlanService(MealPlanRepository mealPlanRepository, PlayerRepository playerRepository,
                           ClubRepository clubRepository, ExpenseRepository expenseRepository, ExpenseService expenseService,
                           BudgetService budgetService, AuditService auditService, Clock clock) {
        this.mealPlanRepository = mealPlanRepository;
        this.playerRepository = playerRepository;
        this.clubRepository = clubRepository;
        this.expenseRepository = expenseRepository;
        this.expenseService = expenseService;
        this.budgetService = budgetService;
        this.auditService = auditService;
        this.clock = clock;
    }

    public record DayRow(MealDay day, LocalDate date, String breakfast, String lunch, String dinner, BigDecimal costPerPlayer) {
    }

    public record WeekPlan(LocalDate weekStart, LocalDate weekEnd, List<DayRow> days, boolean editable, boolean empty,
                           BigDecimal costPerPlayerForWeek, long players, BigDecimal weeklyCost,
                           BigDecimal nutritionRemaining, boolean requested) {
    }

    /** The Monday of the week of a date. */
    public static LocalDate mondayOf(LocalDate date) {
        return date.with(DayOfWeek.MONDAY);
    }

    /** sum(cost per player per day) x players */
    public static BigDecimal weeklyCost(List<BigDecimal> dailyCosts, long players) {
        BigDecimal perPlayer = dailyCosts.stream().filter(c -> c != null).reduce(BigDecimal.ZERO, BigDecimal::add);
        return perPlayer.multiply(BigDecimal.valueOf(players));
    }

    /** The description that marks a week's food budget request (used to stop a second request). */
    static String requestPrefix(LocalDate weekStart) {
        return "Food budget week of " + DMY.format(weekStart);
    }

    @Transactional(readOnly = true)
    public WeekPlan week(Integer clubId, LocalDate anyDay) {
        LocalDate start = mondayOf(anyDay == null ? LocalDate.now(clock) : anyDay);
        Map<MealDay, MealPlan> rows = new EnumMap<>(MealDay.class);
        for (MealPlan m : mealPlanRepository.findByClubIdAndWeekStart(clubId, start)) {
            rows.put(m.getDay(), m);
        }
        List<DayRow> days = new ArrayList<>();
        List<BigDecimal> costs = new ArrayList<>();
        int i = 0;
        for (MealDay d : MealDay.values()) {
            MealPlan m = rows.get(d);
            days.add(new DayRow(d, start.plusDays(i++), m == null ? null : m.getBreakfast(), m == null ? null : m.getLunch(),
                    m == null ? null : m.getDinner(), m == null ? null : m.getCostPerPlayer()));
            costs.add(m == null ? null : m.getCostPerPlayer());
        }
        long players = playerRepository.countByClubIdAndStatusIn(clubId, FED);
        BigDecimal perPlayer = costs.stream().filter(c -> c != null).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean requested = expenseRepository.existsByClubIdAndCategoryAndDescriptionStartingWithAndStatusNot(clubId,
                ExpenseCategory.NUTRITION, requestPrefix(start), ExpenseStatus.REJECTED);
        return new WeekPlan(start, start.plusDays(6), days, !isPast(start), rows.isEmpty(), perPlayer, players,
                weeklyCost(costs, players), budgetService.remaining(clubId, ExpenseCategory.NUTRITION, start), requested);
    }

    @Transactional
    public void save(Integer clubId, Integer userId, MealWeekForm form, String ip) {
        LocalDate start = mondayOf(form.getWeekStart());
        if (isPast(start)) {
            throw new BusinessRuleException(Msg.t("error.mealPlan.aPastWeekCannotBe"));
        }
        BigDecimal total = BigDecimal.ZERO;
        for (MealWeekForm.Day d : form.getDays()) {
            if (d.getDay() == null) {
                continue;
            }
            if (d.getCostPerPlayer() != null && d.getCostPerPlayer().signum() < 0) {
                throw new BusinessRuleException(Msg.t("error.mealPlan.aCostCannotBeNegative"));
            }
            MealPlan m = mealPlanRepository.findByClubIdAndWeekStartAndDay(clubId, start, d.getDay()).orElseGet(() -> {
                MealPlan n = new MealPlan();
                n.setClub(clubRepository.getReferenceById(clubId));
                n.setWeekStart(start);
                n.setDay(d.getDay());
                return n;
            });
            m.setBreakfast(text(d.getBreakfast()));
            m.setLunch(text(d.getLunch()));
            m.setDinner(text(d.getDinner()));
            m.setCostPerPlayer(d.getCostPerPlayer() == null ? BigDecimal.ZERO : d.getCostPerPlayer());
            mealPlanRepository.save(m);
            total = total.add(m.getCostPerPlayer());
        }
        auditService.log(userId, AuditAction.UPDATE, "meal_plans", null, null,
                AuditJson.of("weekStart", start, "costPerPlayerForWeek", total), ip);
    }

    /** Copies last week's plan into this (empty, not past) week. */
    @Transactional
    public int copyLastWeek(Integer clubId, Integer userId, LocalDate anyDay, String ip) {
        LocalDate start = mondayOf(anyDay);
        if (isPast(start)) {
            throw new BusinessRuleException(Msg.t("error.mealPlan.aPastWeekCannotBe"));
        }
        if (mealPlanRepository.existsByClubIdAndWeekStart(clubId, start)) {
            throw new BusinessRuleException(Msg.t("error.mealPlan.thisWeekAlreadyHasA"));
        }
        List<MealPlan> last = mealPlanRepository.findByClubIdAndWeekStart(clubId, start.minusWeeks(1));
        if (last.isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.mealPlan.lastWeekHasNoMeal"));
        }
        for (MealPlan old : last) {
            MealPlan m = new MealPlan();
            m.setClub(old.getClub());
            m.setWeekStart(start);
            m.setDay(old.getDay());
            m.setBreakfast(old.getBreakfast());
            m.setLunch(old.getLunch());
            m.setDinner(old.getDinner());
            m.setCostPerPlayer(old.getCostPerPlayer());
            mealPlanRepository.save(m);
        }
        auditService.log(userId, AuditAction.CREATE, "meal_plans", null, null,
                AuditJson.of("copiedFrom", start.minusWeeks(1), "weekStart", start, "days", last.size()), ip);
        return last.size();
    }

    /** Creates the PENDING NUTRITION expense for the week (through ExpenseService), once per week. */
    @Transactional
    public Expense requestFoodBudget(UserPrincipal manager, LocalDate anyDay, String notes, String ip) {
        Integer clubId = manager.getClubId();
        WeekPlan plan = week(clubId, anyDay);
        if (!plan.editable()) {
            throw new BusinessRuleException(Msg.t("error.mealPlan.theFoodBudgetCannotBe"));
        }
        if (plan.weeklyCost().signum() <= 0) {
            throw new BusinessRuleException(Msg.t("error.mealPlan.enterTheMealPlanWith"));
        }
        if (plan.requested()) {
            throw new BusinessRuleException(Msg.t("error.mealPlan.theFoodBudgetForThis"));
        }
        String text = requestPrefix(plan.weekStart()) + ": " + plan.players() + " players x "
                + Money.format(plan.costPerPlayerForWeek()) + " per player";
        if (notes != null && !notes.isBlank()) {
            text += " - " + notes.trim();
        }
        ExpenseRequestForm form = new ExpenseRequestForm();
        form.setCategory(ExpenseCategory.NUTRITION);
        form.setDescription(text.length() > 255 ? text.substring(0, 255) : text);
        form.setAmount(plan.weeklyCost());
        form.setPaymentMethod(PaymentMethod.BANK);
        return expenseService.request(manager, form, ip);
    }

    private boolean isPast(LocalDate weekStart) {
        return weekStart.plusDays(6).isBefore(LocalDate.now(clock));
    }

    private static String text(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = s.trim();
        return t.length() > 150 ? t.substring(0, 150) : t;
    }
}
