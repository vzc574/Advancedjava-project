package et.epl.service;

import et.epl.dto.WagePaymentForm;
import et.epl.entity.Club;
import et.epl.entity.Contract;
import et.epl.entity.Player;
import et.epl.entity.WagePayment;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.PaymentMethod;
import et.epl.entity.enums.WageStatus;
import et.epl.repository.ContractRepository;
import et.epl.repository.WagePaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WagePaymentServiceTest {

    private static final LocalDate NOVEMBER = LocalDate.of(2026, 11, 1);

    private WagePaymentRepository wages;
    private AuditService audit;
    private WagePaymentService service;
    private WagePayment wage;

    @BeforeEach
    void setUp() {
        wages = mock(WagePaymentRepository.class);
        audit = mock(AuditService.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-15T09:00:00Z"), ZoneId.of("Africa/Addis_Ababa"));
        service = new WagePaymentService(wages, mock(ContractRepository.class), audit, clock);

        Club club = new Club();
        club.setId(1);
        Player player = new Player();
        player.setFirstName("Abel");
        player.setLastName("Tesfaye");
        Contract contract = new Contract();
        contract.setClub(club);
        contract.setPlayer(player);
        wage = new WagePayment();
        wage.setId(10);
        wage.setContract(contract);
        wage.setMonth(NOVEMBER);
        wage.setAmountDue(new BigDecimal("120000"));
        wage.setAmountPaid(BigDecimal.ZERO);
        wage.setStatus(WageStatus.UNPAID);
        when(wages.findById(10)).thenReturn(Optional.of(wage));
    }

    private static WagePaymentForm form(String amount, LocalDate date, PaymentMethod method, String reference) {
        WagePaymentForm f = new WagePaymentForm();
        f.setAmount(new BigDecimal(amount));
        f.setPaymentDate(date);
        f.setMethod(method);
        f.setReference(reference);
        return f;
    }

    // ------------------------------------------------------------------ status calculation

    @Test
    void statusNothingPaidIsUnpaid() {
        assertEquals(WageStatus.UNPAID, WagePaymentService.calculateStatus(new BigDecimal("120000"), BigDecimal.ZERO, NOVEMBER, null));
    }

    @Test
    void statusPartlyPaidIsPartial() {
        assertEquals(WageStatus.PARTIAL, WagePaymentService.calculateStatus(new BigDecimal("120000"),
                new BigDecimal("60000"), NOVEMBER, LocalDate.of(2026, 11, 20)));
    }

    @Test
    void statusFullyPaidOnTheLastDayIsPaid() {
        assertEquals(WageStatus.PAID, WagePaymentService.calculateStatus(new BigDecimal("120000"),
                new BigDecimal("120000"), NOVEMBER, LocalDate.of(2026, 11, 30)));
    }

    @Test
    void statusFullyPaidAfterTheMonthIsLate() {
        assertEquals(WageStatus.LATE, WagePaymentService.calculateStatus(new BigDecimal("120000"),
                new BigDecimal("120000"), NOVEMBER, LocalDate.of(2026, 12, 1)));
    }

    // ------------------------------------------------------------------ recording payments

    @Test
    void partialThenFullPaymentAddUp() {
        service.recordPayment(10, 1, 3, form("50000", LocalDate.of(2026, 11, 25), PaymentMethod.BANK, "CBE-1"), "ip");
        assertEquals(new BigDecimal("50000"), wage.getAmountPaid());
        assertEquals(WageStatus.PARTIAL, wage.getStatus());

        service.recordPayment(10, 1, 3, form("70000", LocalDate.of(2026, 12, 5), PaymentMethod.CASH, ""), "ip");
        assertEquals(0, new BigDecimal("120000").compareTo(wage.getAmountPaid()));
        assertEquals(WageStatus.LATE, wage.getStatus(), "completed after 30 November");
        assertEquals("CASH", wage.getPaymentMethod().name());
        verify(audit, org.mockito.Mockito.times(2)).log(eq(3), eq(AuditAction.UPDATE), eq("wage_payments"), eq(10),
                anyString(), anyString(), eq("ip"));
    }

    @Test
    void overpaymentIsRejected() {
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> service.recordPayment(10, 1, 3,
                form("120000.01", LocalDate.of(2026, 11, 25), PaymentMethod.BANK, "CBE-1"), "ip"));
        assertTrue(e.getMessage().contains("never be more than the amount due"));
        assertEquals(BigDecimal.ZERO, wage.getAmountPaid());
        verify(wages, never()).save(any());
    }

    @Test
    void overpaymentAfterAPartialPaymentIsRejected() {
        service.recordPayment(10, 1, 3, form("100000", LocalDate.of(2026, 11, 25), PaymentMethod.BANK, "CBE-1"), "ip");
        assertThrows(BusinessRuleException.class, () -> service.recordPayment(10, 1, 3,
                form("20000.50", LocalDate.of(2026, 11, 26), PaymentMethod.BANK, "CBE-2"), "ip"));
    }

    @Test
    void referenceIsRequiredForBankTelebirrAndChapa() {
        for (PaymentMethod m : new PaymentMethod[]{PaymentMethod.BANK, PaymentMethod.TELEBIRR, PaymentMethod.CHAPA}) {
            assertThrows(BusinessRuleException.class, () -> service.recordPayment(10, 1, 3,
                    form("1000", LocalDate.of(2026, 11, 25), m, "  "), "ip"), m + " without reference");
        }
        // cash without a reference is allowed
        service.recordPayment(10, 1, 3, form("1000", LocalDate.of(2026, 11, 25), PaymentMethod.CASH, null), "ip");
        assertEquals(WageStatus.PARTIAL, wage.getStatus());
    }

    @Test
    void futureDateIsRejected() {
        assertThrows(BusinessRuleException.class, () -> service.recordPayment(10, 1, 3,
                form("1000", LocalDate.of(2026, 12, 16), PaymentMethod.CASH, null), "ip"));
    }

    @Test
    void wageOfAnotherClubIsForbidden() {
        assertThrows(AccessDeniedException.class, () -> service.recordPayment(10, 2, 3,
                form("1000", LocalDate.of(2026, 11, 25), PaymentMethod.CASH, null), "ip"));
    }
}
