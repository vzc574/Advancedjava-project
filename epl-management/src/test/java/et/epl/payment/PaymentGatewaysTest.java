package et.epl.payment;

import et.epl.entity.enums.PaymentMethod;
import et.epl.service.BusinessRuleException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The manual gateway handles every method today; a Phase 2 gateway placed before it takes over its own methods. */
class PaymentGatewaysTest {

    private static PaymentRequest request(PaymentMethod method, String reference) {
        return new PaymentRequest(PaymentRequest.PaymentPurpose.WAGE, 1, 1, new BigDecimal("1000.00"), method, reference,
                LocalDate.of(2026, 10, 1), "Test Player");
    }

    @Test
    void manualGatewayKeepsTheTypedReference() {
        PaymentResult r = PaymentGateways.manualOnly().process(request(PaymentMethod.TELEBIRR, " TB123 "));
        assertEquals(PaymentResult.Status.COMPLETED, r.status());
        assertEquals("TB123", r.reference());
        assertEquals("MANUAL", r.gateway());
        assertNull(PaymentGateways.manualOnly().process(request(PaymentMethod.CASH, null)).reference());
    }

    @Test
    void aSpecificGatewayComesBeforeTheManualOne() {
        PaymentGateway telebirr = new PaymentGateway() {
            public String name() { return "TELEBIRR"; }
            public boolean supports(PaymentMethod m) { return m == PaymentMethod.TELEBIRR; }
            public PaymentResult process(PaymentRequest r) { return PaymentResult.completed("TB-ONLINE-9", name()); }
        };
        PaymentGateways gateways = new PaymentGateways(List.of(telebirr, new ManualPaymentGateway()));
        assertEquals("TELEBIRR", gateways.process(request(PaymentMethod.TELEBIRR, null)).gateway());
        assertEquals("MANUAL", gateways.process(request(PaymentMethod.BANK, "B1")).gateway());
    }

    @Test
    void failedOrPendingPaymentsStopTheTransaction() {
        PaymentGateway failing = new PaymentGateway() {
            public String name() { return "CHAPA"; }
            public boolean supports(PaymentMethod m) { return m == PaymentMethod.CHAPA; }
            public PaymentResult process(PaymentRequest r) { return PaymentResult.failed(name(), "insufficient balance"); }
        };
        PaymentGateway pending = new PaymentGateway() {
            public String name() { return "TELEBIRR"; }
            public boolean supports(PaymentMethod m) { return m == PaymentMethod.TELEBIRR; }
            public PaymentResult process(PaymentRequest r) { return new PaymentResult(PaymentResult.Status.PENDING, "X", name(), null); }
        };
        PaymentGateways gateways = new PaymentGateways(List.of(failing, pending, new ManualPaymentGateway()));
        assertThrows(BusinessRuleException.class, () -> gateways.process(request(PaymentMethod.CHAPA, null)));
        assertThrows(BusinessRuleException.class, () -> gateways.process(request(PaymentMethod.TELEBIRR, null)));
        assertEquals(PaymentResult.Status.FAILED,
                new ManualPaymentGateway().process(new PaymentRequest(PaymentRequest.PaymentPurpose.EXPENSE, 1, 1, BigDecimal.ZERO,
                        PaymentMethod.BANK, "R", LocalDate.of(2026, 1, 1), "x")).status());
    }
}
