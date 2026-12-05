package et.epl.service.ticket;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Stage 15A: every minute, unpaid ticket orders whose 15 minutes are over are EXPIRED and their seats released.
 * Safe to run twice (conditional UPDATE per order). Off in the tests (they call expireDue themselves).
 */
@Component
@ConditionalOnProperty(name = "app.tickets.expiry-enabled", havingValue = "true", matchIfMissing = true)
public class TicketExpiryScheduler {

    private static final Logger log = LoggerFactory.getLogger(TicketExpiryScheduler.class);

    private final TicketOrderService orderService;

    public TicketExpiryScheduler(TicketOrderService orderService) {
        this.orderService = orderService;
    }

    @Scheduled(fixedDelay = 60, initialDelay = 20, timeUnit = TimeUnit.SECONDS)
    public void run() {
        try {
            orderService.expireDue();
        } catch (RuntimeException e) {
            // tried again in a minute
            log.error("Expiring ticket orders failed", e);
        }
    }
}
