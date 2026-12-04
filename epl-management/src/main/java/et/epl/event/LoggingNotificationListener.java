package et.epl.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * The only notification "channel" of Phase 1: one log line per event, written AFTER the transaction committed
 * (a rolled-back payment never produces a notification). fallbackExecution: events of the daily job (no transaction)
 * are delivered immediately. Phase 2 adds SmsNotificationListener, EmailNotificationListener, TelegramNotificationListener
 * in the same way; the services stay unchanged.
 * <p>
 * No personal data beyond ids, names and amounts is written; no national ids, phone numbers or passwords.
 */
@Component
public class LoggingNotificationListener {

    private static final Logger log = LoggerFactory.getLogger("et.epl.notifications");

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(SalaryPaidEvent e) {
        log.info("SALARY_PAID wage={} player={} club={} month={} amount={} remaining={} status={}", e.wagePaymentId(),
                e.playerId(), e.clubId(), e.month(), e.amount(), e.remaining(), e.status());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(WageOverdueEvent e) {
        log.info("WAGE_OVERDUE player={} club={} months={} owed={} since={}", e.playerId(), e.clubId(), e.monthsUnpaid(),
                e.amountOwed(), e.oldestMonth());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(ExpenseSubmittedEvent e) {
        log.info("EXPENSE_SUBMITTED expense={} club={} category={} amount={} highRisk={}", e.expenseId(), e.clubId(),
                e.category(), e.amount(), e.highRisk());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(ExpenseDecidedEvent e) {
        log.info("EXPENSE_DECIDED expense={} club={} status={} amount={}", e.expenseId(), e.clubId(), e.status(), e.amount());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(ContractEndingSoonEvent e) {
        log.info("CONTRACT_ENDING contract={} player={} club={} end={} daysLeft={}", e.contractId(), e.playerId(), e.clubId(),
                e.endDate(), e.daysLeft());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(TransferStatusChangedEvent e) {
        log.info("TRANSFER_STATUS transfer={} player={} {} -> {}", e.transferId(), e.playerId(), e.oldStatus(), e.newStatus());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(ComplaintStatusChangedEvent e) {
        log.info("COMPLAINT_STATUS complaint={} player={} {} -> {}", e.complaintId(), e.playerId(), e.oldStatus(), e.newStatus());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(AuctionOutbidEvent e) {
        log.info("AUCTION_OUTBID listing={} outbidClub={} leadingClub={} amount={}", e.listingId(), e.outbidClubId(),
                e.newLeadingClubId(), e.newAmount());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(AlertRaisedEvent e) {
        log.info("ALERT_RAISED key={} rule={} club={} severity={}", e.alertKey(), e.ruleCode(), e.clubId(), e.severity());
    }
}
