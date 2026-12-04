package et.epl.service;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pushes live updates of the transfer market to the browsers (STOMP, see WebSocketConfig).
 * Messages are sent only AFTER the database transaction has committed, so nobody ever sees a bid
 * that was rolled back.
 */
@Component
public class MarketEvents {

    public static final String MARKET_TOPIC = "/topic/market";

    private final SimpMessagingTemplate messaging;
    private final Clock clock;

    public MarketEvents(SimpMessagingTemplate messaging, Clock clock) {
        this.messaging = messaging;
        this.clock = clock;
    }

    public static String auctionTopic(Integer listingId) {
        return "/topic/auction/" + listingId;
    }

    /** A bid was accepted. */
    public void bidPlaced(Integer listingId, BigDecimal amount, String clubName, Integer clubId, LocalDateTime bidTime,
                          LocalDateTime endTime, long bidCount, BigDecimal minNextBid, boolean extended) {
        Map<String, Object> m = base("BID", listingId);
        m.put("amount", amount);
        m.put("clubName", clubName);
        m.put("clubId", clubId);
        m.put("bidTime", bidTime == null ? null : bidTime.toString());
        m.put("endTime", endTime.toString());
        m.put("bidCount", bidCount);
        m.put("minNextBid", minNextBid);
        m.put("extended", extended);
        sendAfterCommit(auctionTopic(listingId), m);
        sendAfterCommit(MARKET_TOPIC, m);
    }

    /** The auction ended (scheduler) or was cancelled by the seller. winner = null when nobody bid. */
    public void auctionEnded(Integer listingId, String type, String winnerClub, BigDecimal amount) {
        Map<String, Object> m = base(type, listingId);
        m.put("winnerClub", winnerClub);
        m.put("amount", amount);
        sendAfterCommit(auctionTopic(listingId), m);
        sendAfterCommit(MARKET_TOPIC, m);
    }

    /** A new player was listed. */
    public void listed(Integer listingId) {
        sendAfterCommit(MARKET_TOPIC, base("LISTED", listingId));
    }

    private Map<String, Object> base(String type, Integer listingId) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type);
        m.put("listingId", listingId);
        m.put("serverTime", LocalDateTime.now(clock).toString());
        return m;
    }

    private void sendAfterCommit(String destination, Object payload) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    messaging.convertAndSend(destination, payload);
                }
            });
        } else {
            messaging.convertAndSend(destination, payload);
        }
    }
}
