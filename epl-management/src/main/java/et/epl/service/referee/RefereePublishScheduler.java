package et.epl.service.referee;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Stage 16A: every 5 minutes, assignments whose publication time arrived are marked published (and audited).
 * Visibility itself depends only on the time (RefereeAssignmentService.isPublic), so a late run never hides or shows
 * anything early. Off in the tests.
 */
@Component
@ConditionalOnProperty(name = "app.referees.publish-enabled", havingValue = "true", matchIfMissing = true)
public class RefereePublishScheduler {

    private static final Logger log = LoggerFactory.getLogger(RefereePublishScheduler.class);

    private final RefereeAssignmentService assignmentService;

    public RefereePublishScheduler(RefereeAssignmentService assignmentService) {
        this.assignmentService = assignmentService;
    }

    @Scheduled(fixedDelay = 5, initialDelay = 1, timeUnit = TimeUnit.MINUTES)
    public void run() {
        try {
            int n = assignmentService.publishDue();
            if (n > 0) {
                log.info("{} referee assignment(s) published", n);
            }
        } catch (RuntimeException e) {
            log.error("Publishing referee assignments failed", e);
        }
    }
}
