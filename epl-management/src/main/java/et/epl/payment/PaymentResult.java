package et.epl.payment;

/**
 * The outcome of a payment.
 *
 * @param status    COMPLETED (money moved / recorded), PENDING (an online gateway confirms later, Phase 2), FAILED
 * @param reference the reference to store (the user's one for manual payments, the gateway's transaction id online)
 * @param gateway   name of the gateway that handled it
 * @param message   reason when FAILED (shown to the user), otherwise null
 */
public record PaymentResult(Status status, String reference, String gateway, String message) {

    public enum Status { COMPLETED, PENDING, FAILED }

    public static PaymentResult completed(String reference, String gateway) {
        return new PaymentResult(Status.COMPLETED, reference, gateway, null);
    }

    public static PaymentResult failed(String gateway, String message) {
        return new PaymentResult(Status.FAILED, null, gateway, message);
    }
}
