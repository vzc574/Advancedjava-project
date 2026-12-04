package et.epl.service;

import et.epl.entity.enums.PaymentSchedule;
import et.epl.service.CommercialService.ScheduledPayment;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PaymentScheduleTest {

    private static final LocalDate START = LocalDate.of(2026, 7, 1);
    private static final LocalDate END = LocalDate.of(2028, 6, 30);

    private static BigDecimal sum(List<ScheduledPayment> ps) {
        return ps.stream().map(ScheduledPayment::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void once() {
        List<ScheduledPayment> ps = CommercialService.schedule(new BigDecimal("1500000.00"), START, END, PaymentSchedule.ONCE);
        assertEquals(1, ps.size());
        assertEquals(START, ps.get(0).dueDate());
        assertEquals(new BigDecimal("1500000.00"), ps.get(0).amount());
    }

    @Test
    void quarterlyOverTwoYearsIsEightPayments() {
        List<ScheduledPayment> ps = CommercialService.schedule(new BigDecimal("8000000"), START, END, PaymentSchedule.QUARTERLY);
        assertEquals(8, ps.size());
        assertEquals(LocalDate.of(2026, 10, 1), ps.get(1).dueDate());
        assertEquals(LocalDate.of(2028, 4, 1), ps.get(7).dueDate());
        assertEquals(0, new BigDecimal("8000000").compareTo(sum(ps)));
    }

    @Test
    void monthlyWithRoundingPutsTheDifferenceOnTheLastPayment() {
        // 1,000,000 / 24 = 41,666.666... -> 23 x 41,666.66 + last 41,666.82
        List<ScheduledPayment> ps = CommercialService.schedule(new BigDecimal("1000000"), START, END, PaymentSchedule.MONTHLY);
        assertEquals(24, ps.size());
        assertEquals(new BigDecimal("41666.66"), ps.get(0).amount());
        assertEquals(new BigDecimal("41666.82"), ps.get(23).amount());
        assertEquals(0, new BigDecimal("1000000").compareTo(sum(ps)), "total is exact");
    }

    @Test
    void yearlyWithOddCents() {
        // 3 years, 100.01 -> 33.33, 33.33, 33.35
        List<ScheduledPayment> ps = CommercialService.schedule(new BigDecimal("100.01"), START, START.plusYears(3),
                PaymentSchedule.YEARLY);
        assertEquals(3, ps.size());
        assertEquals(List.of(new BigDecimal("33.33"), new BigDecimal("33.33"), new BigDecimal("33.35")),
                ps.stream().map(ScheduledPayment::amount).toList());
        assertEquals(0, new BigDecimal("100.01").compareTo(sum(ps)));
    }

    @Test
    void endDateExactlyOnADueDateIsNotAnExtraPayment() {
        // one year YEARLY: 2026-07-01 .. 2027-07-01 -> one payment, not two
        assertEquals(1, CommercialService.schedule(BigDecimal.TEN, START, START.plusYears(1), PaymentSchedule.YEARLY).size());
    }

    @Test
    void invalidInput() {
        assertThrows(BusinessRuleException.class, () -> CommercialService.schedule(BigDecimal.ZERO, START, END, PaymentSchedule.ONCE));
        assertThrows(BusinessRuleException.class, () -> CommercialService.schedule(BigDecimal.TEN, END, START, PaymentSchedule.ONCE));
    }
}
