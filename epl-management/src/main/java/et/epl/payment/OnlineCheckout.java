package et.epl.payment;

/**
 * Stage 15A: a gateway where the BUYER pays on the provider's page (Telebirr, Chapa). The flow:
 * <ol>
 *   <li>{@link #startCheckout} registers the payment and returns the URL the buyer is sent to;</li>
 *   <li>the provider tells the application the result (callback); the application then asks the gateway with
 *       {@link PaymentGateway#process} and the provider's transaction id as reference, which answers COMPLETED only for a
 *       transaction that really succeeded with that amount.</li>
 * </ol>
 * Today only {@link MockTelebirrGateway} (dev profile). Real Telebirr / Chapa come in Stage 19.
 */
public interface OnlineCheckout {

    /** Same as {@link PaymentGateway#name()}. */
    String name();

    /**
     * Registers a checkout and returns the URL (path inside this application for the mock) to send the buyer to.
     *
     * @param request   purpose TICKETS, recordId = ticket_orders.id, amount = order total
     * @param returnKey what the provider gives back to the callback (the order code)
     */
    String startCheckout(PaymentRequest request, String returnKey);
}
