package et.epl.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.YearMonth;

/**
 * Creates the payroll (UNPAID wage rows for every ACTIVE contract) automatically
 * at 01:00 on the 1st of every month, Ethiopian time. Directors can also run it with the
 * "Generate payroll" button; running it twice never creates duplicates.
 */
@Component
public class PayrollScheduler {

    private static final Logger log = LoggerFactory.getLogger(PayrollScheduler.class);

    private final WagePaymentService wagePaymentService;
    private final Clock clock;

    public PayrollScheduler(WagePaymentService wagePaymentService, Clock clock) {
        this.wagePaymentService = wagePaymentService;
        this.clock = clock;
    }

    // second minute hour day-of-month month day-of-week
    @Scheduled(cron = "0 0 1 1 * *", zone = "Africa/Addis_Ababa")
    public void monthlyPayroll() {
        YearMonth month = YearMonth.now(clock);
        WagePaymentService.PayrollResult result = wagePaymentService.generatePayroll(month, null, null, "scheduler");
        log.info("Payroll {}: {} wage rows created, {} already existed", month, result.created(), result.skipped());
    }
}
