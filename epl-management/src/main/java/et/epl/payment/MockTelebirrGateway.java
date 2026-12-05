package et.epl.payment;

import et.epl.entity.enums.PaymentMethod;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * DEV PROFILE ONLY: a pretend Telebirr, so the whole ticket flow can be shown without a real provider.
 * <ul>
 *   <li>{@link #startCheckout} creates a transaction (in memory) and returns the test page /tickets/mock-telebirr/{txn};</li>
 *   <li>on that page the tester chooses "payment succeeds" or "payment fails" ({@link #complete});</li>
 *   <li>{@link #process} (the server-side check after the callback) answers COMPLETED only for a SUCCEEDED transaction
 *       of exactly that amount, otherwise FAILED.</li>
 * </ul>
 * The transactions are lost on restart (dev only). Never active in prod: there the manual confirmation is used.
 */
@Component
@Profile("dev")
@Order(1)
public class MockTelebirrGateway implements PaymentGateway, OnlineCheckout {

    public static final String NAME = "MOCK_TELEBIRR";

    public enum TxnStatus { WAITING, SUCCEEDED, FAILED }

    /** One pretend transaction. */
    public record Txn(String id, String returnKey, BigDecimal amount, TxnStatus status) {
    }

    private final Map<String, Txn> transactions = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    @Override
    public String name() {
        return NAME;
    }

    /**
     * False: wages, expenses and commercial payments keep the manual gateway (the user types the reference of a payment
     * made outside). Ticket orders call this gateway by name ({@link PaymentGateways#process(PaymentRequest, String)}).
     */
    @Override
    public boolean supports(PaymentMethod method) {
        return false;
    }

    @Override
    public String startCheckout(PaymentRequest request, String returnKey) {
        byte[] b = new byte[8];
        random.nextBytes(b);
        String id = "MTB" + HexFormat.of().withUpperCase().formatHex(b);
        transactions.put(id, new Txn(id, returnKey, request.amount(), TxnStatus.WAITING));
        return "/tickets/mock-telebirr/" + id;
    }

    public Optional<Txn> find(String id) {
        return Optional.ofNullable(id == null ? null : transactions.get(id));
    }

    /** The tester's choice on the test page. Only a WAITING transaction changes. */
    public Optional<Txn> complete(String id, boolean success) {
        Txn t = transactions.computeIfPresent(id, (k, old) -> old.status() != TxnStatus.WAITING ? old
                : new Txn(old.id(), old.returnKey(), old.amount(), success ? TxnStatus.SUCCEEDED : TxnStatus.FAILED));
        return Optional.ofNullable(t);
    }

    @Override
    public PaymentResult process(PaymentRequest request) {
        Txn t = request.reference() == null ? null : transactions.get(request.reference());
        if (t == null) {
            return PaymentResult.failed(NAME, "unknown transaction");
        }
        if (t.status() != TxnStatus.SUCCEEDED) {
            return PaymentResult.failed(NAME, "transaction " + t.status());
        }
        if (request.amount() == null || t.amount().compareTo(request.amount()) != 0) {
            return PaymentResult.failed(NAME, "amount does not match");
        }
        return PaymentResult.completed(t.id(), NAME);
    }
}
