package et.epl.service;

import et.epl.entity.Expense;
import et.epl.entity.MealPlan;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.ExpenseStatus;
import et.epl.entity.enums.MealDay;
import et.epl.entity.enums.Role;
import et.epl.repository.ClubRepository;
import et.epl.repository.ExpenseRepository;
import et.epl.repository.MealPlanRepository;
import et.epl.repository.PlayerRepository;
import et.epl.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MealPlanServiceTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 14);   // the clock is Tuesday 15/12/2026

    private final MealPlanRepository plans = mock(MealPlanRepository.class);
    private final PlayerRepository players = mock(PlayerRepository.class);
    private final ExpenseRepository expenses = mock(ExpenseRepository.class);
    private final ExpenseService expenseService = mock(ExpenseService.class);
    private MealPlanService service;
    private final UserPrincipal manager = new UserPrincipal(2, "manager1", "x", "Manager", Role.MANAGER, 1, "Club", null, true, true);

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-15T09:00:00Z"), ZoneId.of("Africa/Addis_Ababa"));
        service = new MealPlanService(plans, players, mock(ClubRepository.class), expenses, expenseService,
                mock(BudgetService.class), mock(AuditService.class), clock);
        List<MealPlan> week = new ArrayList<>();
        for (MealDay d : MealDay.values()) {
            MealPlan m = new MealPlan();
            m.setDay(d);
            m.setWeekStart(MONDAY);
            m.setCostPerPlayer(new BigDecimal("450"));
            week.add(m);
        }
        when(plans.findByClubIdAndWeekStart(1, MONDAY)).thenReturn(week);
        when(players.countByClubIdAndStatusIn(eq(1), any())).thenReturn(25L);
    }

    @Test
    void weeklyCostIsSumTimesPlayers() {
        assertThat(MealPlanService.weeklyCost(Arrays.asList(new BigDecimal("450"), null, new BigDecimal("500.50")), 25))
                .isEqualByComparingTo("23762.50");
        MealPlanService.WeekPlan w = service.week(1, LocalDate.of(2026, 12, 17));
        assertThat(w.weekStart()).isEqualTo(MONDAY);
        assertThat(w.costPerPlayerForWeek()).isEqualByComparingTo("3150");    // 7 x 450
        assertThat(w.weeklyCost()).isEqualByComparingTo("78750");             // 3,150 x 25
        assertThat(w.editable()).isTrue();
    }

    @Test
    void foodBudgetIsRequestedThroughExpenseService() {
        Expense e = new Expense();
        e.setAmount(new BigDecimal("78750"));
        when(expenseService.request(eq(manager), any(), any())).thenReturn(e);
        service.requestFoodBudget(manager, MONDAY, "Fasting period", "ip");
        verify(expenseService).request(eq(manager), any(), eq("ip"));
    }

    @Test
    void foodBudgetCannotBeRequestedTwice() {
        when(expenses.existsByClubIdAndCategoryAndDescriptionStartingWithAndStatusNot(eq(1), eq(ExpenseCategory.NUTRITION),
                anyString(), eq(ExpenseStatus.REJECTED))).thenReturn(true);
        assertThatThrownBy(() -> service.requestFoodBudget(manager, MONDAY, null, "ip"))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("already requested");
        verify(expenseService, never()).request(any(), any(), any());
    }

    @Test
    void pastWeekCannotBeChanged() {
        assertThatThrownBy(() -> service.copyLastWeek(1, 2, LocalDate.of(2026, 12, 1), "ip"))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("past week");
    }
}
