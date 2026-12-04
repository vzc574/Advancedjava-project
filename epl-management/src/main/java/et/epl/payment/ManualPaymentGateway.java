package et.epl.payment;

import et.epl.entity.enums.PaymentMethod;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * The current behaviour: the money was paid outside the system (bank, Telebirr app, cash) and the user types the
 * reference. Nothing is called; the payment is COMPLETED with that reference. It supports every method and is asked
 * LAST, so a real Telebirr / Chapa gateway added in Phase 2 takes over its methods automatically.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class ManualPaymentGateway implements PaymentGateway {

    public static final String NAME = "MANUAL";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean supports(PaymentMethod method) {
        return true;
    }

    @Override
    public PaymentResult process(PaymentRequest request) {
        if (request.amount() == null || request.amount().signum() <= 0) {
            return PaymentResult.failed(NAME, "amount must be positive");
        }
        String reference = request.reference() == null || request.reference().isBlank() ? null : request.reference().trim();
        return PaymentResult.completed(reference, NAME);
    }
}
