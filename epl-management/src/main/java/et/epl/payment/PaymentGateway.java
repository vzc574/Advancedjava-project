package et.epl.payment;

import et.epl.entity.enums.PaymentMethod;

/**
 * One way to move money: today only {@link ManualPaymentGateway} (the user paid outside the system and types the
 * reference). Phase 2 adds TelebirrGateway / ChapaGateway as new @Component classes; the services do not change,
 * because they only call {@link PaymentGateways#process(PaymentRequest)}.
 */
public interface PaymentGateway {

    /** Short name stored in the audit log, e.g. "MANUAL", "TELEBIRR". */
    String name();

    /** True if this gateway handles the method (null = no method, e.g. a sponsor's bank transfer to the club). */
    boolean supports(PaymentMethod method);

    /** Executes or records the payment. Must not throw for a refused payment: return status FAILED with a message. */
    PaymentResult process(PaymentRequest request);
}
