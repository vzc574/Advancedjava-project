package et.epl.service;

import et.epl.dto.ExpensePaidForm;
import et.epl.entity.Club;
import et.epl.entity.Expense;
import et.epl.entity.User;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.ExpenseStatus;
import et.epl.entity.enums.PaymentMethod;
import et.epl.entity.enums.Role;
import et.epl.repository.ClubRepository;
import et.epl.repository.ExpenseRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExpenseServiceTest {

    private ExpenseRepository expenses;
    private BudgetService budgets;
    private ExpenseService service;
    private Expense expense;

    private final UserPrincipal director3 = principal(3, Role.DIRECTOR, 1);
    private final UserPrincipal director7 = principal(7, Role.DIRECTOR, 1);
    private final UserPrincipal manager5 = principal(5, Role.MANAGER, 1);
    private final UserPrincipal otherClubDirector = principal(9, Role.DIRECTOR, 2);

    private static UserPrincipal principal(int id, Role role, int clubId) {
        return new UserPrincipal(id, "u" + id, "x", "User " + id, role, clubId, "Club", null, true, true);
    }

    private static User user(int id) {
        User u = new User();
        u.setId(id);
        return u;
    }

    @BeforeEach
    void setUp() {
        expenses = mock(ExpenseRepository.class);
        budgets = mock(BudgetService.class);
        UserRepository users = mock(UserRepository.class);
        when(users.getReferenceById(any())).thenAnswer(inv -> user(inv.getArgument(0)));
        Clock clock = Clock.fixed(Instant.parse("2026-12-15T09:00:00Z"), ZoneId.of("Africa/Addis_Ababa"));
        service = new ExpenseService(expenses, users, mock(ClubRepository.class), budgets,
                mock(ImageStorageService.class), mock(AuditService.class),
                new RiskPolicy(new BigDecimal("500000"), new BigDecimal("50000")), clock,
                mock(et.epl.repository.TripRepository.class), mock(et.epl.repository.HotelBookingRepository.class),
                mock(et.epl.repository.TransportBookingRepository.class));

        Club club = new Club();
        club.setId(1);
        expense = new Expense();
        expense.setId(20);
        expense.setClub(club);
        expense.setCategory(ExpenseCategory.TRAVEL);
        expense.setAmount(new BigDecimal("95000"));
        expense.setPaymentMethod(PaymentMethod.BANK);
        expense.setRequestedBy(user(3));                    // requested by director 3
        expense.setStatus(ExpenseStatus.PENDING);
        expense.setRequestDate(LocalDateTime.of(2026, 12, 10, 10, 0));
        when(expenses.findById(20)).thenReturn(Optional.of(expense));
    }

    @Test
    void requesterCannotApproveOwnRequest() {
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> service.approve(20, director3, "ip"));
        assertTrue(e.getMessage().contains("cannot approve or reject"));
        verify(expenses, never()).decide(any(), any(), any(), any(), any(), any());
    }

    @Test
    void requesterCannotRejectOwnRequestEither() {
        assertThrows(BusinessRuleException.class, () -> service.reject(20, director3, "no reason", "ip"));
        verify(expenses, never()).decide(any(), any(), any(), any(), any(), any());
    }

    @Test
    void anotherDirectorOfTheClubCanApprove() {
        when(expenses.decide(eq(20), eq(ExpenseStatus.PENDING), eq(ExpenseStatus.APPROVED), any(), any(), any()))
                .thenReturn(1);
        assertNull(service.approve(20, director7, "ip"), "no budget for TRAVEL -> no warning");
    }

    @Test
    void onlyDirectorsOfTheSameClubMayDecide() {
        assertThrows(AccessDeniedException.class, () -> service.approve(20, manager5, "ip"));
        assertThrows(AccessDeniedException.class, () -> service.approve(20, otherClubDirector, "ip"));
    }

    @Test
    void approvingAnAlreadyDecidedRequestIsRejected() {
        expense.setStatus(ExpenseStatus.REJECTED);
        assertThrows(BusinessRuleException.class, () -> service.approve(20, director7, "ip"));
        expense.setStatus(ExpenseStatus.PAID);
        assertThrows(BusinessRuleException.class, () -> service.reject(20, director7, "too late", "ip"));
        verify(expenses, never()).decide(any(), any(), any(), any(), any(), any());
    }

    @Test
    void markPaidOnlyFromApproved() {
        ExpensePaidForm form = new ExpensePaidForm();
        form.setPaymentReference("CBE-1");
        form.setPaidDate(LocalDate.of(2026, 12, 14));
        expense.setStatus(ExpenseStatus.PENDING);
        assertThrows(BusinessRuleException.class, () -> service.markPaid(20, director7, form, "ip"));
        expense.setStatus(ExpenseStatus.REJECTED);
        assertThrows(BusinessRuleException.class, () -> service.markPaid(20, director7, form, "ip"));
        verify(expenses, never()).markPaid(any(), any(), any(), any(), any(), any());
    }

    @Test
    void cashNeedsAReceiptToBeMarkedPaid() {
        expense.setStatus(ExpenseStatus.APPROVED);
        expense.setPaymentMethod(PaymentMethod.CASH);
        ExpensePaidForm form = new ExpensePaidForm();
        form.setPaymentReference("CASH-VOUCHER-7");
        form.setPaidDate(LocalDate.of(2026, 12, 14));
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> service.markPaid(20, director7, form, "ip"));
        assertTrue(e.getMessage().contains("receipt is required"));
    }

    @Test
    void secondDirectorClickingAtTheSameTimeGetsAnError() {
        // the conditional UPDATE ... WHERE status = 'PENDING' changed 0 rows: someone else decided first
        when(expenses.decide(any(), any(), any(), any(), any(), any())).thenReturn(0);
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> service.approve(20, director7, "ip"));
        assertTrue(e.getMessage().contains("changed by someone else"));
    }

    @Test
    void rejectNeedsAReason() {
        assertThrows(BusinessRuleException.class, () -> service.reject(20, director7, "   ", "ip"));
    }

    @Test
    void highRiskFlag() {
        RiskPolicy risk = new RiskPolicy(new BigDecimal("500000"), new BigDecimal("50000"));
        assertTrue(risk.isHighRisk(new BigDecimal("500000"), PaymentMethod.BANK));
        assertTrue(risk.isHighRisk(new BigDecimal("50000"), PaymentMethod.CASH));
        assertTrue(!risk.isHighRisk(new BigDecimal("49999.99"), PaymentMethod.CASH));
        assertTrue(!risk.isHighRisk(new BigDecimal("499999"), PaymentMethod.TELEBIRR));
    }
}
