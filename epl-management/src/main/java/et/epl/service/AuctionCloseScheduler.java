package et.epl.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Every 30 seconds: auctions whose end time has passed are CLOSED (one transaction per auction, see
 * ListingService.closeIfDue). Running it twice changes nothing the second time.
 * Turned off with app.market.auto-close-enabled=false (the tests do that and call closeDue() themselves).
 */
@Component
@ConditionalOnProperty(name = "app.market.auto-close-enabled", havingValue = "true", matchIfMissing = true)
public class AuctionCloseScheduler {

    private static final Logger log = LoggerFactory.getLogger(AuctionCloseScheduler.class);

    private final ListingService listingService;

    public AuctionCloseScheduler(ListingService listingService) {
        this.listingService = listingService;
    }

    @Scheduled(fixedDelay = 30, initialDelay = 15, timeUnit = TimeUnit.SECONDS)
    public void run() {
        closeDue();
    }

    /** Closes every due auction. Returns how many were closed now. */
    public int closeDue() {
        int closed = 0;
        for (Integer id : listingService.idsToClose()) {
            try {
                ListingService.CloseResult r = listingService.closeIfDue(id);
                if (r.closed()) {
                    closed++;
                    log.info("Auction {} closed: {}", id, r.transferId() == null ? "no bids" :
                            "transfer " + r.transferId() + " to " + r.winnerClub() + " for " + r.fee());
                }
            } catch (RuntimeException e) {
                // one broken auction must not stop the others; it is tried again in 30 seconds
                log.error("Closing auction {} failed", id, e);
            }
        }
        return closed;
    }
}
