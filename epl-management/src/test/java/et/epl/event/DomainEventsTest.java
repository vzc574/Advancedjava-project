package et.epl.event;

import et.epl.dto.WagePaymentForm;
import et.epl.entity.enums.PaymentMethod;
import et.epl.service.WagePaymentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Paying a wage publishes SalaryPaidEvent; listeners get it only AFTER the commit, never after a rollback.
 * This test commits for real, so it puts the wage row back exactly as it was afterwards.
 */
@SpringBootTest
class DomainEventsTest {

    /** Collects what a listener receives after the commit, and what was published at all. */
    static class Collector {
        final List<SalaryPaidEvent> published = new CopyOnWriteArrayList<>();
        final List<SalaryPaidEvent> afterCommit = new CopyOnWriteArrayList<>();

        @EventListener
        public void published(SalaryPaidEvent e) {
            published.add(e);
        }

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        public void committed(SalaryPaidEvent e) {
            afterCommit.add(e);
        }
    }

    @TestConfiguration
    static class Config {
        @Bean
        Collector salaryCollector() {
            return new Collector();
        }
    }

    @Autowired WagePaymentService wagePaymentService;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired Collector collector;

    private Integer wageId;
    private Integer clubId;
    private Map<String, Object> original;

    @BeforeEach
    void pickAnUnpaidWage() {
        Map<String, Object> row = jdbc.queryForMap("SELECT w.id, c.club_id FROM wage_payments w JOIN contracts c ON c.id = w.contract_id "
                + "WHERE w.amount_due > w.amount_paid ORDER BY w.id LIMIT 1");
        wageId = ((Number) row.get("id")).intValue();
        clubId = ((Number) row.get("club_id")).intValue();
        original = jdbc.queryForMap("SELECT amount_paid, status, payment_date, payment_method, payment_reference "
                + "FROM wage_payments WHERE id = ?", wageId);
        collector.published.clear();
        collector.afterCommit.clear();
    }

    @AfterEach
    void putTheWageBack() {
        jdbc.update("UPDATE wage_payments SET amount_paid = ?, status = ?, payment_date = ?, payment_method = ?, payment_reference = ? "
                        + "WHERE id = ?", original.get("amount_paid"), original.get("status"), original.get("payment_date"),
                original.get("payment_method"), original.get("payment_reference"), wageId);
    }

    private WagePaymentForm form() {
        WagePaymentForm f = new WagePaymentForm();
        f.setAmount(new BigDecimal("100.00"));
        f.setPaymentDate(LocalDate.now());
        f.setMethod(PaymentMethod.BANK);
        f.setReference("EVT-TEST-1");
        return f;
    }

    @Test
    void salaryPaidEventIsDeliveredAfterTheCommit() {
        tx.executeWithoutResult(status -> {
            wagePaymentService.recordPayment(wageId, clubId, 3, form(), "127.0.0.1");
            assertEquals(1, collector.published.size(), "published inside the transaction");
            assertTrue(collector.afterCommit.isEmpty(), "not delivered before the commit");
        });
        assertEquals(1, collector.afterCommit.size());
        SalaryPaidEvent e = collector.afterCommit.get(0);
        assertEquals(wageId, e.wagePaymentId());
        assertEquals(clubId, e.clubId());
        assertEquals(0, new BigDecimal("100.00").compareTo(e.amount()));
        assertEquals("EVT-TEST-1", jdbc.queryForObject("SELECT payment_reference FROM wage_payments WHERE id = ?", String.class, wageId),
                "the manual gateway kept the typed reference");
    }

    @Test
    void noSalaryPaidEventAfterARollback() {
        tx.executeWithoutResult(status -> {
            wagePaymentService.recordPayment(wageId, clubId, 3, form(), "127.0.0.1");
            status.setRollbackOnly();
        });
        assertEquals(1, collector.published.size());
        assertTrue(collector.afterCommit.isEmpty(), "a rolled-back payment never notifies anyone");
        assertEquals(0, ((BigDecimal) original.get("amount_paid")).compareTo(
                jdbc.queryForObject("SELECT amount_paid FROM wage_payments WHERE id = ?", BigDecimal.class, wageId)));
    }
}
