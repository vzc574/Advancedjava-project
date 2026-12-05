package et.epl.payment;

import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Chooses the gateway for a payment: the first one (in @Order) that supports the method. The manual gateway
 * supports everything and comes last. Services call {@link #process(PaymentRequest)} and store the returned reference.
 */
@Component
public class PaymentGateways {

    private final List<PaymentGateway> gateways;

    public PaymentGateways(List<PaymentGateway> gateways) {
        this.gateways = List.copyOf(gateways);
    }

    /** Only the manual gateway (unit tests). */
    public static PaymentGateways manualOnly() {
        return new PaymentGateways(List.of(new ManualPaymentGateway()));
    }

    public PaymentGateway gatewayFor(PaymentRequest request) {
        return gateways.stream().filter(g -> g.supports(request.method())).findFirst()
                .orElseThrow(() -> new IllegalStateException("No payment gateway for " + request.method()));
    }

    /**
     * Stage 15A: the online checkout (buyer is sent to the provider's page), if a gateway offers one. Only the dev profile
     * has one today ({@link MockTelebirrGateway}); in production ticket payments are confirmed by hand by the club.
     */
    public java.util.Optional<OnlineCheckout> onlineCheckout() {
        return gateways.stream().filter(g -> g instanceof OnlineCheckout).map(g -> (OnlineCheckout) g).findFirst();
    }

    /**
     * Like {@link #process(PaymentRequest)}, but with the gateway named (e.g. {@link ManualPaymentGateway#NAME} when a club
     * user confirms a payment received outside the system, even if an online gateway supports the method).
     */
    public PaymentResult process(PaymentRequest request, String gatewayName) {
        PaymentGateway gateway = gateways.stream().filter(g -> g.name().equals(gatewayName)).findFirst()
                .orElseThrow(() -> new IllegalStateException("No payment gateway " + gatewayName));
        return check(gateway, gateway.process(request));
    }

    /**
     * Processes the payment. FAILED -> BusinessRuleException (the caller's transaction is rolled back).
     * PENDING is for online gateways (Phase 2) and is refused until a confirmation flow exists.
     */
    public PaymentResult process(PaymentRequest request) {
        PaymentGateway gateway = gatewayFor(request);
        return check(gateway, gateway.process(request));
    }

    private static PaymentResult check(PaymentGateway gateway, PaymentResult result) {
        switch (result.status()) {
            case COMPLETED -> {
                return result;
            }
            case PENDING -> throw new BusinessRuleException(Msg.t("error.payment.pendingNotSupported", gateway.name()));
            default -> throw new BusinessRuleException(Msg.t("error.payment.failed", gateway.name(),
                    result.message() == null ? "" : result.message()));
        }
    }
}
