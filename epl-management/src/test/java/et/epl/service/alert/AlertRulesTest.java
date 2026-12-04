package et.epl.service.alert;

import et.epl.config.AppProperties;
import et.epl.repository.OversightQueries;
import et.epl.service.AlertService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Every alert rule fires once on matching data and stays quiet on data just inside the limit. */
class AlertRulesTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    static final LocalDateTime NOW = TODAY.atTime(10, 0);

    /** Test data: every list can be filled by the test. */
    static class Data implements AlertData {
        final List<OversightQueries.UnpaidRow> unpaid = new ArrayList<>();
        final List<OversightQueries.ExpenseRow> expenses = new ArrayList<>();
        final List<BudgetLine> budget = new ArrayList<>();
        final List<OversightQueries.TripRow> trips = new ArrayList<>();
        final List<OversightQueries.TransferRow> transfers = new ArrayList<>();
        final List<OversightQueries.CommercialRow> payments = new ArrayList<>();
        final List<OversightQueries.ReversalRow> reversals = new ArrayList<>();
        final List<OversightQueries.LossRow> losses = new ArrayList<>();
        final List<OversightQueries.Reconciliation> reconciliation = new ArrayList<>();

        public LocalDate today() { return TODAY; }
        public List<OversightQueries.UnpaidRow> unpaidPlayers(int minMonths) {
            return unpaid.stream().filter(u -> u.monthsUnpaid() >= minMonths).toList();
        }
        public List<OversightQueries.ExpenseRow> expenses() { return expenses; }
        public List<BudgetLine> budgetLines() { return budget; }
        public List<OversightQueries.TripRow> trips() { return trips; }
        public List<OversightQueries.TransferRow> transfers() { return transfers; }
        public List<OversightQueries.CommercialRow> overduePayments(LocalDate dueBefore) {
            return payments.stream().filter(p -> p.dueDate().isBefore(dueBefore)).toList();
        }
        public List<OversightQueries.ReversalRow> reversals(LocalDate since) {
            return reversals.stream().filter(r -> !r.date().isBefore(since)).toList();
        }
        public List<OversightQueries.LossRow> losses(LocalDate since) {
            return losses.stream().filter(l -> !l.date().toLocalDate().isBefore(since)).toList();
        }
        public List<OversightQueries.Reconciliation> reconciliation() { return reconciliation; }
    }

    private AppProperties app;
    private Data data;

    @BeforeEach
    void setUp() {
        app = mock(AppProperties.class);
        when(app.risk()).thenReturn(new AppProperties.Risk(new BigDecimal("500000"), new BigDecimal("50000"), 3, 3, 100, 3, 1, 1, 80, 2, 1));
        when(app.alerts()).thenReturn(new AppProperties.Alerts(2, 3, 3, 7, 80, 5, 30, 3, 30, 10, 30, 5));
        when(app.trip()).thenReturn(new AppProperties.Trip(10));
        data = new Data();
    }

    static OversightQueries.ExpenseRow expense(int id, String category, String amount, String method, boolean receipt,
                                               int requester, LocalDateTime requested, LocalDateTime decided, String status) {
        return new OversightQueries.ExpenseRow(id, 1, "Club A", category, "Expense " + id, new BigDecimal(amount), method, receipt,
                requester, "User " + requester, decided == null ? null : 9, decided == null ? null : "Director",
                status, requested, decided, null, receipt ? "/uploads/r.pdf" : null);
    }

    private List<Alert> run(AlertRule rule) {
        return rule.evaluate(data);
    }

    @Test
    void unpaidWages() {
        UnpaidWagesRule rule = new UnpaidWagesRule(app);
        data.unpaid.add(new OversightQueries.UnpaidRow(1, "One", 1, "Club A", new BigDecimal("50000"), 1, TODAY.withDayOfMonth(1)));
        assertEquals(0, run(rule).size(), "1 month unpaid: no alert");
        data.unpaid.add(new OversightQueries.UnpaidRow(2, "Two", 1, "Club A", new BigDecimal("60000"), 2, TODAY.minusMonths(1).withDayOfMonth(1)));
        List<Alert> a = run(rule);
        assertEquals(1, a.size());
        assertEquals(Severity.MEDIUM, a.get(0).severity());
        data.unpaid.add(new OversightQueries.UnpaidRow(3, "Three", 1, "Club A", BigDecimal.TEN, 2, TODAY));
        data.unpaid.add(new OversightQueries.UnpaidRow(4, "Four", 1, "Club A", BigDecimal.TEN, 3, TODAY));
        assertTrue(run(rule).stream().allMatch(x -> x.severity() == Severity.HIGH), "3+ players unpaid: HIGH");
    }

    @Test
    void highRiskExpense() {
        HighRiskExpenseRule rule = new HighRiskExpenseRule(app);
        data.expenses.add(expense(1, "EQUIPMENT", "499999", "BANK_TRANSFER", true, 5, NOW, null, "PENDING"));
        data.expenses.add(expense(2, "EQUIPMENT", "49999", "CASH", true, 5, NOW, null, "PENDING"));
        assertEquals(0, run(rule).size());
        data.expenses.add(expense(3, "EQUIPMENT", "500000", "BANK_TRANSFER", true, 5, NOW, null, "PENDING"));
        data.expenses.add(expense(4, "EQUIPMENT", "50000", "CASH", true, 5, NOW, null, "PENDING"));
        List<Alert> a = run(rule);
        assertEquals(2, a.size());
        assertEquals(Severity.MEDIUM, a.stream().filter(x -> x.key().endsWith("exp3")).findFirst().orElseThrow().severity());
        assertEquals(Severity.HIGH, a.stream().filter(x -> x.key().endsWith("exp4")).findFirst().orElseThrow().severity());
    }

    @Test
    void cashWithoutReceipt() {
        CashWithoutReceiptRule rule = new CashWithoutReceiptRule(app);
        data.expenses.add(expense(1, "MEDICAL", "1000", "CASH", true, 5, NOW, NOW, "PAID"));
        data.expenses.add(expense(2, "MEDICAL", "1000", "CASH", false, 5, NOW, null, "PENDING"));
        assertEquals(0, run(rule).size());
        data.expenses.add(expense(3, "MEDICAL", "1000", "CASH", false, 5, NOW, NOW, "APPROVED"));
        assertEquals(1, run(rule).size());
    }

    @Test
    void splitPurchases() {
        SplitPurchaseRule rule = new SplitPurchaseRule(app);
        // 3 equipment expenses of 450,000 (90% of the limit) by user 5 within 7 days: one HIGH alert
        data.expenses.add(expense(1, "EQUIPMENT", "450000", "BANK_TRANSFER", true, 5, NOW.minusDays(6), null, "PENDING"));
        data.expenses.add(expense(2, "EQUIPMENT", "420000", "BANK_TRANSFER", true, 5, NOW.minusDays(3), null, "PENDING"));
        assertEquals(0, run(rule).size(), "only 2 expenses");
        data.expenses.add(expense(3, "EQUIPMENT", "480000", "BANK_TRANSFER", true, 5, NOW, null, "PENDING"));
        List<Alert> a = run(rule);
        assertEquals(1, a.size());
        assertEquals(Severity.HIGH, a.get(0).severity());
        assertEquals(new BigDecimal("1350000"), a.get(0).amount());
    }

    @Test
    void splitPurchasesNotFired() {
        SplitPurchaseRule rule = new SplitPurchaseRule(app);
        // spread over more than 7 days
        data.expenses.add(expense(1, "EQUIPMENT", "450000", "BANK_TRANSFER", true, 5, NOW.minusDays(10), null, "PENDING"));
        data.expenses.add(expense(2, "EQUIPMENT", "450000", "BANK_TRANSFER", true, 5, NOW.minusDays(5), null, "PENDING"));
        data.expenses.add(expense(3, "EQUIPMENT", "450000", "BANK_TRANSFER", true, 5, NOW, null, "PENDING"));
        // under 80% of the limit, other requester, other category, at the limit (already a high-risk alert)
        data.expenses.add(expense(4, "EQUIPMENT", "399999", "BANK_TRANSFER", true, 5, NOW, null, "PENDING"));
        data.expenses.add(expense(5, "EQUIPMENT", "450000", "BANK_TRANSFER", true, 6, NOW, null, "PENDING"));
        data.expenses.add(expense(6, "MEDICAL", "450000", "BANK_TRANSFER", true, 5, NOW, null, "PENDING"));
        data.expenses.add(expense(7, "EQUIPMENT", "500000", "BANK_TRANSFER", true, 5, NOW, null, "PENDING"));
        assertEquals(0, run(rule).size());
    }

    @Test
    void budgetOver() {
        BudgetOverRule rule = new BudgetOverRule(app);
        data.budget.add(new AlertData.BudgetLine(1, "Club A", "2026/27", "TRAVEL", new BigDecimal("100000"), new BigDecimal("100000")));
        assertEquals(0, run(rule).size(), "exactly 100%");
        data.budget.add(new AlertData.BudgetLine(1, "Club A", "2026/27", "MEDICAL", new BigDecimal("100000"), new BigDecimal("100001")));
        assertEquals(1, run(rule).size());
    }

    @Test
    void trip() {
        TripRule rule = new TripRule(app);
        data.trips.add(new OversightQueries.TripRow(1, 1, "Club A", "Hawassa", TODAY, new BigDecimal("100000"),
                new BigDecimal("110000"), "COMPLETED", false, false, null));
        assertEquals(0, run(rule).size(), "10% over is allowed");
        data.trips.add(new OversightQueries.TripRow(2, 1, "Club A", "Bahir Dar", TODAY, new BigDecimal("100000"),
                new BigDecimal("110001"), "COMPLETED", true, false, "Closer to the stadium"));
        List<Alert> a = run(rule);
        assertEquals(2, a.size(), "trip 2: not the cheapest hotel and over budget");
    }

    @Test
    void transfer() {
        TransferRule rule = new TransferRule(app);
        data.transfers.add(new OversightQueries.TransferRow(1, 1, "Club A", null, null, "Free Agent", BigDecimal.ZERO,
                BigDecimal.ZERO, null, "APPROVED", TODAY, null));
        data.transfers.add(new OversightQueries.TransferRow(2, 1, "Club A", 2, "Club B", "Fair", new BigDecimal("1000000"),
                new BigDecimal("50000"), "Agent", "APPROVED", TODAY, null));
        assertEquals(0, run(rule).size(), "free agent for 0, commission exactly 5%");
        data.transfers.add(new OversightQueries.TransferRow(3, 1, "Club A", 2, "Club B", "Zero", BigDecimal.ZERO,
                BigDecimal.ZERO, null, "PENDING", TODAY, "Friendly deal"));
        data.transfers.add(new OversightQueries.TransferRow(4, 1, "Club A", 2, "Club B", "Rich", new BigDecimal("1000000"),
                new BigDecimal("50001"), "Agent", "APPROVED", TODAY, null));
        List<Alert> a = run(rule);
        assertEquals(2, a.size());
        assertEquals(Severity.HIGH, a.stream().filter(x -> x.key().contains("ZERO_FEE")).findFirst().orElseThrow().severity());
    }

    @Test
    void commercialOverdue() {
        CommercialOverdueRule rule = new CommercialOverdueRule(app);
        data.payments.add(new OversightQueries.CommercialRow(1, 1, "Club A", "Bank", "SPONSORSHIP", new BigDecimal("100000"), TODAY.minusDays(30)));
        assertEquals(0, run(rule).size(), "30 days late is not more than 30");
        data.payments.add(new OversightQueries.CommercialRow(2, 1, "Club A", "TV", "TV_RIGHTS", new BigDecimal("100000"), TODAY.minusDays(31)));
        assertEquals(1, run(rule).size());
    }

    @Test
    void incomeReversals() {
        IncomeReversalRule rule = new IncomeReversalRule(app);
        for (int i = 1; i <= 3; i++) {
            data.reversals.add(new OversightQueries.ReversalRow(i, 1, "Club A", BigDecimal.TEN, TODAY.minusDays(i)));
        }
        data.reversals.add(new OversightQueries.ReversalRow(9, 1, "Club A", BigDecimal.TEN, TODAY.minusDays(40)));   // too old
        assertEquals(0, run(rule).size());
        data.reversals.add(new OversightQueries.ReversalRow(4, 1, "Club A", BigDecimal.TEN, TODAY));
        List<Alert> a = run(rule);
        assertEquals(1, a.size());
        assertTrue(a.get(0).key().endsWith("rev4"), "the key names the newest reversal");
    }

    @Test
    void inventoryLoss() {
        InventoryLossRule rule = new InventoryLossRule(app);
        data.losses.add(new OversightQueries.LossRow(1, 1, "Club A", "Balls", 10, NOW.minusDays(2), "Lost"));
        assertEquals(0, run(rule).size(), "10 items is not more than 10");
        data.losses.add(new OversightQueries.LossRow(2, 1, "Club A", "Bibs", 1, NOW, "Lost"));
        assertEquals(1, run(rule).size());
    }

    @Test
    void fundingMismatch() {
        FundingMismatchRule rule = new FundingMismatchRule(app);
        data.reconciliation.add(new OversightQueries.Reconciliation(1, "Club A", new BigDecimal("25000000"), new BigDecimal("25000000.00")));
        assertEquals(0, run(rule).size(), "equal amounts (scale ignored)");
        data.reconciliation.add(new OversightQueries.Reconciliation(2, "Club B", new BigDecimal("18000000"), BigDecimal.ZERO));
        List<Alert> a = run(rule);
        assertEquals(1, a.size());
        assertEquals(Severity.HIGH, a.get(0).severity());
        assertEquals(new BigDecimal("18000000"), a.get(0).amount());
    }

    @Test
    void quickApproval() {
        QuickApprovalRule rule = new QuickApprovalRule(app);
        data.expenses.add(expense(1, "MEDICAL", "1000", "BANK_TRANSFER", true, 5, NOW, NOW.plusMinutes(5), "APPROVED"));
        data.expenses.add(expense(2, "TRANSFER", "1000", "BANK_TRANSFER", true, 5, NOW, NOW, "APPROVED"));   // system-created
        assertEquals(0, run(rule).size());
        data.expenses.add(expense(3, "MEDICAL", "1000", "BANK_TRANSFER", true, 5, NOW, NOW.plusMinutes(4), "APPROVED"));
        List<Alert> a = run(rule);
        assertEquals(1, a.size());
        assertEquals(Severity.LOW, a.get(0).severity());
    }

    @Test
    void serviceSortsBySeverityThenDateAndSurvivesAFailingRule() {
        AlertRule broken = new AlertRule() {
            public String code() { return "BROKEN"; }
            public String title() { return "Broken"; }
            public List<Alert> evaluate(AlertData d) { throw new IllegalStateException("bug"); }
        };
        data.reconciliation.add(new OversightQueries.Reconciliation(2, "Club B", new BigDecimal("1"), BigDecimal.ZERO));
        data.expenses.add(expense(3, "MEDICAL", "1000", "BANK_TRANSFER", true, 5, NOW, NOW.plusMinutes(1), "APPROVED"));
        data.expenses.add(expense(4, "MEDICAL", "1000", "CASH", false, 5, NOW.minusDays(3), NOW.minusDays(2), "PAID"));
        List<Alert> all = AlertService.evaluate(List.of(broken, new QuickApprovalRule(app), new CashWithoutReceiptRule(app),
                new FundingMismatchRule(app)), data);
        assertEquals(List.of(Severity.HIGH, Severity.MEDIUM, Severity.LOW), all.stream().map(Alert::severity).toList());
    }
}
