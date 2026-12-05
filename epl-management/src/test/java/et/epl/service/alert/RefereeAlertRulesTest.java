package et.epl.service.alert;

import et.epl.repository.OversightQueries;
import et.epl.repository.RefereeQueries;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Stage 16A: the referee and integrity alert rules on hand-made rows (no database). */
class RefereeAlertRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);

    static class Data implements AlertData {
        final List<RefereeQueries.MainWithClub> main = new ArrayList<>();
        final List<RefereeQueries.LateChange> late = new ArrayList<>();
        final List<RefereeQueries.WaitingIntegrity> waiting = new ArrayList<>();
        final List<RefereeQueries.ReportVsSheet> reports = new ArrayList<>();
        final List<RefereeQueries.UnpaidFee> fees = new ArrayList<>();
        final List<RefereeQueries.OpenDecline> declines = new ArrayList<>();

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
        @Override public List<RefereeQueries.MainWithClub> refereeMainWithClub() { return main; }
        @Override public List<RefereeQueries.LateChange> refereeLateChanges() { return late; }
        @Override public List<RefereeQueries.WaitingIntegrity> integrityWaiting() { return waiting; }
        @Override public List<RefereeQueries.ReportVsSheet> refereeReports() { return reports; }
        @Override public List<RefereeQueries.UnpaidFee> refereeUnpaidFees() { return fees; }
        @Override public List<RefereeQueries.OpenDecline> refereeOpenDeclines() { return declines; }
    }

    private static List<String> keys(List<Alert> alerts) {
        return alerts.stream().map(Alert::key).toList();
    }

    @Test
    void sameMainRefereeThreeTimesWithAClub() {
        Data d = new Data();
        d.main.add(new RefereeQueries.MainWithClub(1, "Ref One", 4, "Fasil Kenema", "2026/27", 3));   // fires
        d.main.add(new RefereeQueries.MainWithClub(2, "Ref Two", 4, "Fasil Kenema", "2026/27", 2));   // only twice
        List<Alert> a = new RefereeSameClubRule().evaluate(d);
        assertEquals(List.of("REFEREE_SAME_CLUB:ref1:club4:2026/27"), keys(a));
        assertEquals(Severity.HIGH, a.get(0).severity());
    }

    @Test
    void lateChangeIsReported() {
        Data d = new Data();
        LocalDateTime kickOff = TODAY.plusDays(1).atTime(16, 0);
        d.late.add(new RefereeQueries.LateChange(9, 70, "A - B", 4, "Fasil Kenema", kickOff, "MAIN", "Ref", kickOff.minusHours(5)));
        List<Alert> a = new RefereeLateChangeRule().evaluate(d);
        assertEquals(List.of("REFEREE_LATE_CHANGE:a9"), keys(a));
        assertTrue(a.get(0).title().contains("5 h"));
        assertTrue(new RefereeLateChangeRule().evaluate(new Data()).isEmpty());
    }

    @Test
    void integrityReportWithoutActionAfterSevenDays() {
        Data d = new Data();
        d.waiting.add(new RefereeQueries.WaitingIntegrity(1, "BRIBERY", TODAY.minusDays(8).atTime(9, 0)));    // fires
        d.waiting.add(new RefereeQueries.WaitingIntegrity(2, "BETTING", TODAY.minusDays(3).atTime(9, 0)));    // too recent
        List<Alert> a = new IntegrityWaitingRule().evaluate(d);
        assertEquals(List.of("INTEGRITY_NO_ACTION:r1"), keys(a));
        assertEquals(Severity.HIGH, a.get(0).severity());
        assertEquals(null, a.get(0).clubId());
    }

    @Test
    void reportAndSheetDisagree() {
        Data d = new Data();
        LocalDateTime when = TODAY.minusDays(1).atTime(16, 0);
        var yellow = new RefereeQueries.Card(11, "Player A", "YELLOW");
        var red = new RefereeQueries.Card(12, "Player B", "RED");
        // same score and cards: no alert
        d.reports.add(new RefereeQueries.ReportVsSheet(1, "A - B", 4, "Fasil Kenema", when, 2, 1, 2, 1, List.of(yellow), List.of(yellow)));
        // different score
        d.reports.add(new RefereeQueries.ReportVsSheet(2, "A - B", 4, "Fasil Kenema", when, 2, 1, 1, 1, List.of(), List.of()));
        // a red card only in the report
        d.reports.add(new RefereeQueries.ReportVsSheet(3, "A - B", 4, "Fasil Kenema", when, 0, 0, 0, 0, List.of(yellow), List.of(yellow, red)));
        List<Alert> a = new RefereeReportMismatchRule().evaluate(d);
        assertEquals(List.of("REFEREE_REPORT_MISMATCH:fx2", "REFEREE_REPORT_MISMATCH:fx3"), keys(a));
        assertTrue(a.get(1).description().contains("Player B"));
    }

    @Test
    void feesUnpaidAfterThirtyDays() {
        Data d = new Data();
        LocalDateTime old = TODAY.minusDays(40).atTime(16, 0);
        d.fees.add(new RefereeQueries.UnpaidFee(1, 50, "A - B", 4, "Fasil Kenema", old, "MAIN", "Ref", new BigDecimal("5000.00")));
        d.fees.add(new RefereeQueries.UnpaidFee(2, 50, "A - B", 4, "Fasil Kenema", old, "FOURTH", "Ref 4", new BigDecimal("2500.00")));
        d.fees.add(new RefereeQueries.UnpaidFee(3, 51, "C - D", 1, "Saint George", TODAY.minusDays(10).atTime(16, 0), "MAIN", "Ref",
                new BigDecimal("5000.00")));   // only 10 days
        List<Alert> a = new RefereeFeesUnpaidRule().evaluate(d);
        assertEquals(List.of("REFEREE_FEES_UNPAID:fx50"), keys(a));
        assertEquals(0, new BigDecimal("7500.00").compareTo(a.get(0).amount()));
    }

    @Test
    void declinedNotReplaced() {
        Data d = new Data();
        d.declines.add(new RefereeQueries.OpenDecline(60, "A - B", 4, "Fasil Kenema", TODAY.plusDays(3).atTime(16, 0), "MAIN", "Ref"));
        List<Alert> a = new RefereeDeclinedRule().evaluate(d);
        assertEquals(List.of("REFEREE_DECLINED:fx60:MAIN"), keys(a));
        assertFalse(new RefereeDeclinedRule().evaluate(new Data()).iterator().hasNext());
    }
}
