package et.epl.service.alert;

import et.epl.repository.OversightQueries;
import et.epl.repository.TicketQueries;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Stage 15A: the four ticket alert rules on hand-made rows (no database). */
class TicketAlertRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);

    static class Data implements AlertData {
        final List<TicketQueries.FixtureTickets> fixtures = new ArrayList<>();
        final List<TicketQueries.Confirmation> confirmations = new ArrayList<>();

        public LocalDate today() { return TODAY; }
        public List<OversightQueries.UnpaidRow> unpaidPlayers(int minMonths) { return List.of(); }
        public List<OversightQueries.ExpenseRow> expenses() { return List.of(); }
        public List<BudgetLine> budgetLines() { return List.of(); }
        public List<OversightQueries.TripRow> trips() { return List.of(); }
        public List<OversightQueries.TransferRow> transfers() { return List.of(); }
        public List<OversightQueries.CommercialRow> overduePayments(LocalDate dueBefore) { return List.of(); }
        public List<OversightQueries.ReversalRow> reversals(LocalDate since) { return List.of(); }
        public List<OversightQueries.LossRow> losses(LocalDate since) { return List.of(); }
        public List<OversightQueries.Reconciliation> reconciliation() { return List.of(); }
        @Override public List<TicketQueries.FixtureTickets> ticketFixtures() { return fixtures; }
        @Override public List<TicketQueries.Confirmation> ticketConfirmations() { return confirmations; }
    }

    private static TicketQueries.FixtureTickets row(int id, String status, int daysAgo, String paid, long seats, long scanned,
                                                    String settledGross, String income) {
        BigDecimal gross = settledGross == null ? null : new BigDecimal(settledGross);
        return new TicketQueries.FixtureTickets(id, 4, "Fasil Kenema", "Fasil Kenema - Hawassa City",
                TODAY.minusDays(daysAgo).atTime(16, 0), status, new BigDecimal(paid), seats, scanned, gross != null, gross,
                gross == null ? null : gross.divide(BigDecimal.TEN), gross == null ? null : gross.subtract(gross.divide(BigDecimal.TEN)),
                new BigDecimal(income));
    }

    @Test
    void unsettledAfterThreeDays() {
        Data d = new Data();
        d.fixtures.add(row(1, "PLAYED", 4, "1000", 10, 9, null, "0"));     // fires
        d.fixtures.add(row(2, "PLAYED", 2, "1000", 10, 9, null, "0"));     // only 2 days ago
        d.fixtures.add(row(3, "PLAYED", 9, "1000", 10, 9, "1000", "1000")); // settled
        d.fixtures.add(row(4, "PLAYED", 9, "0", 0, 0, null, "0"));          // nothing sold
        d.fixtures.add(row(5, "SCHEDULED", 9, "500", 5, 0, null, "0"));     // not played
        List<Alert> a = new TicketUnsettledRule().evaluate(d);
        assertEquals(List.of("TICKET_UNSETTLED:fx1"), a.stream().map(Alert::key).toList());
        assertEquals(Severity.MEDIUM, a.get(0).severity());
    }

    @Test
    void moreScannedThanSoldIsHigh() {
        Data d = new Data();
        d.fixtures.add(row(1, "PLAYED", 1, "1000", 10, 11, null, "0"));
        d.fixtures.add(row(2, "PLAYED", 1, "1000", 10, 10, null, "0"));
        List<Alert> a = new TicketScanOverflowRule().evaluate(d);
        assertEquals(1, a.size());
        assertEquals("TICKET_SCAN_OVERFLOW:fx1", a.get(0).key());
        assertEquals(Severity.HIGH, a.get(0).severity());
    }

    @Test
    void ticketIncomeDifferentFromSettlement() {
        Data d = new Data();
        d.fixtures.add(row(1, "PLAYED", 5, "1000", 10, 9, "1000", "0"));      // income reversed
        d.fixtures.add(row(2, "PLAYED", 5, "1000", 10, 9, "1000", "1500"));   // extra income
        d.fixtures.add(row(3, "PLAYED", 5, "1000", 10, 9, "1000.00", "1000")); // equal (scale ignored)
        d.fixtures.add(row(4, "PLAYED", 5, "1000", 10, 9, null, "0"));        // not settled: rule (a)'s job
        List<Alert> a = new TicketIncomeMismatchRule().evaluate(d);
        assertEquals(List.of("TICKET_INCOME_MISMATCH:fx1", "TICKET_INCOME_MISMATCH:fx2"), a.stream().map(Alert::key).toList());
        assertEquals(0, new BigDecimal("500").compareTo(a.get(1).amount()));
    }

    @Test
    void manyManualConfirmationsInShortTime() {
        Data d = new Data();
        LocalDateTime t = TODAY.atTime(10, 0);
        for (int i = 0; i < 10; i++) {               // user 7: 10 within 27 minutes -> fires
            d.confirmations.add(new TicketQueries.Confirmation(7, "Director Seven", 4, "Fasil Kenema", t.plusMinutes(i * 3L)));
        }
        for (int i = 0; i < 9; i++) {                // user 8: 9 within 30 minutes -> no
            d.confirmations.add(new TicketQueries.Confirmation(8, "Director Eight", 4, "Fasil Kenema", t.plusMinutes(i * 3L)));
        }
        for (int i = 0; i < 12; i++) {               // user 9: 12 spread over 6 hours -> no
            d.confirmations.add(new TicketQueries.Confirmation(9, "Director Nine", 4, "Fasil Kenema", t.plusMinutes(i * 30L)));
        }
        List<Alert> a = new TicketManualConfirmationsRule().evaluate(d);
        assertEquals(1, a.size());
        assertTrue(a.get(0).key().startsWith("TICKET_MANUAL_CONFIRMATIONS:u7:"));
    }
}
