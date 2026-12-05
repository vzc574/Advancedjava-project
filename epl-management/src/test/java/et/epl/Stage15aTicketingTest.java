package et.epl;

import et.epl.dto.TicketBuyForm;
import et.epl.entity.Ticket;
import et.epl.entity.TicketOrder;
import et.epl.entity.enums.PaymentMethod;
import et.epl.entity.enums.Role;
import et.epl.repository.TicketCategoryRepository;
import et.epl.repository.TicketRepository;
import et.epl.security.UserPrincipal;
import et.epl.service.AlertService;
import et.epl.service.BusinessRuleException;
import et.epl.service.FixtureService;
import et.epl.service.alert.Alert;
import et.epl.service.ticket.TicketCodes;
import et.epl.service.ticket.TicketOrderService;
import et.epl.service.ticket.TicketSalesService;
import et.epl.service.ticket.TicketScanService;
import et.epl.service.ticket.TicketScanService.Outcome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Stage 15A digital ticketing on the real MySQL (Testcontainers): never oversold under concurrency, expiry, anti-scalping
 * limits, gate scanning (once only, also with two gates at once; forged QR codes), settlement and postponement.
 *
 * NOT rolled back (several tests use real concurrent transactions). Every test makes its own fixtures of
 * Fasil Kenema (club 4, Fasiledes Stadium: 20,000 seats, revenue share 10 %) against Hawassa City (club 5),
 * in season "2026/27" week 90, so the demo data the other tests use is not touched.
 */
@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class Stage15aTicketingTest {

    private static final int HOME = 4;
    private static final int AWAY = 5;
    private static final int STADIUM = 4;
    private static final AtomicInteger PHONE = new AtomicInteger(10_000_000);

    @Autowired JdbcTemplate jdbc;
    @Autowired TicketOrderService orders;
    @Autowired TicketSalesService sales;
    @Autowired TicketScanService scans;
    @Autowired TicketCodes codes;
    @Autowired TicketCategoryRepository categories;
    @Autowired TicketRepository tickets;
    @Autowired FixtureService fixtureService;
    @Autowired AlertService alertService;
    @Autowired Clock clock;

    private UserPrincipal director;
    private UserPrincipal gate;
    private UserPrincipal otherClubGate;

    @BeforeAll
    void users() {
        int directorId = user("director4test", Role.DIRECTOR, HOME);
        int gateId = user("gate4test", Role.GATE, HOME);
        director = principal(directorId, Role.DIRECTOR, HOME);
        gate = principal(gateId, Role.GATE, HOME);
        Integer gate2 = jdbc.queryForObject("SELECT id FROM users WHERE username = 'gate2'", Integer.class);
        otherClubGate = principal(gate2, Role.GATE, 2);
    }

    // ===================================================================== helpers

    private int user(String username, Role role, int clubId) {
        List<Integer> ids = jdbc.queryForList("SELECT id FROM users WHERE username = ?", Integer.class, username);
        if (!ids.isEmpty()) {
            return ids.get(0);
        }
        jdbc.update("INSERT INTO users (username, password_hash, full_name, role, club_id) VALUES (?, 'x', ?, ?, ?)",
                username, "Test " + username, role.name(), clubId);
        return jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Integer.class, username);
    }

    private static UserPrincipal principal(int id, Role role, int clubId) {
        return new UserPrincipal(id, "u" + id, "x", "Test user", role, clubId, "Club", null, true, true);
    }

    private int insert(String sql, Object... args) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, key);
        return key.getKey().intValue();
    }

    /** A SCHEDULED fixture of club 4 at home, ticket sale open. */
    private int fixture(LocalDateTime when) {
        return insert("INSERT INTO fixtures (season, week, home_club_id, away_club_id, stadium_id, match_date, status, "
                + "ticket_sales_open) VALUES ('2026/27', 90, ?, ?, ?, ?, 'SCHEDULED', TRUE)", HOME, AWAY, STADIUM, when);
    }

    private int futureFixture() {
        return fixture(LocalDateTime.now(clock).plusDays(5).withNano(0));
    }

    private int category(int fixtureId, String name, String price, int capacity) {
        return insert("INSERT INTO ticket_categories (fixture_id, name, price, capacity) VALUES (?, ?, ?, ?)",
                fixtureId, name, new BigDecimal(price), capacity);
    }

    private static String newPhone() {
        return "+2519" + PHONE.incrementAndGet();
    }

    private static TicketBuyForm form(int categoryId, int quantity, String phone) {
        TicketBuyForm f = new TicketBuyForm();
        f.setCategoryId(categoryId);
        f.setQuantity(quantity);
        f.setBuyerName("Test Fan");
        f.setBuyerPhone(phone);
        return f;
    }

    private TicketOrder buy(int fixtureId, int categoryId, int quantity) {
        return orders.placeOrder(fixtureId, form(categoryId, quantity, newPhone()), "127.0.0.1");
    }

    private TicketOrder buyAndPay(int fixtureId, int categoryId, int quantity) {
        TicketOrder o = buy(fixtureId, categoryId, quantity);
        orders.confirmManual(o.getId(), HOME, director.getId(), PaymentMethod.TELEBIRR, "TBR-" + o.getId(), "127.0.0.1");
        return o;
    }

    private int sold(int categoryId) {
        return categories.soldNow(categoryId);
    }

    private String status(int orderId) {
        return jdbc.queryForObject("SELECT status FROM ticket_orders WHERE id = ?", String.class, orderId);
    }

    private static void asRoot(String sql, Object... args) throws Exception {
        try (Connection con = TestDatabase.rootConnection(); PreparedStatement ps = con.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            ps.executeUpdate();
        }
    }

    private static <T> List<Future<T>> atOnce(int threads, Callable<T> task) throws Exception {
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<T>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                return task.call();
            }));
        }
        ready.await(10, TimeUnit.SECONDS);
        go.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(60, TimeUnit.SECONDS));
        return results;
    }

    // ===================================================================== never oversold

    @Test
    void twentyBuyersForTheLastTenSeatsExactlyTenSucceed() throws Exception {
        int fx = futureFixture();
        int cat = category(fx, "Open", "100.00", 10);
        List<Future<Boolean>> results = atOnce(20, () -> {
            try {
                buy(fx, cat, 1);
                return true;
            } catch (BusinessRuleException e) {
                return false;
            }
        });
        int ok = 0;
        for (Future<Boolean> r : results) {
            if (r.get()) {
                ok++;
            }
        }
        assertEquals(10, ok, "exactly the free seats are sold");
        assertEquals(10, sold(cat));
        assertEquals(10, jdbc.queryForObject("SELECT SUM(quantity) FROM ticket_orders WHERE category_id = ?", Integer.class, cat));
        assertThrows(BusinessRuleException.class, () -> buy(fx, cat, 1));
    }

    @Test
    void capacityOfAllCategoriesCannotExceedTheStadium() {
        int fx = futureFixture();
        category(fx, "Main", "50.00", 19_000);
        et.epl.dto.TicketCategoryForm f = new et.epl.dto.TicketCategoryForm();
        f.setName("Extra");
        f.setPrice(new BigDecimal("80"));
        f.setCapacity(1_001);   // 19,000 + 1,001 > 20,000
        assertThrows(BusinessRuleException.class, () -> sales.addCategory(HOME, fx, f, director.getId(), "127.0.0.1"));
        f.setCapacity(1_000);
        assertNotNull(sales.addCategory(HOME, fx, f, director.getId(), "127.0.0.1").getId());
        // another club's director: 403
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> sales.addCategory(1, fx, f, director.getId(), "127.0.0.1"));
    }

    // ===================================================================== expiry

    @Test
    void expiryReleasesTheSeatsAndRunningItTwiceChangesNothing() throws Exception {
        int fx = futureFixture();
        int cat = category(fx, "Covered", "200.00", 50);
        TicketOrder o = buy(fx, cat, 3);
        TicketOrder other = buy(fx, cat, 2);
        assertEquals(5, sold(cat));
        orders.expireDue();
        assertEquals("PENDING_PAYMENT", status(o.getId()), "not expired before its time");

        asRoot("UPDATE ticket_orders SET expires_at = NOW() - INTERVAL 1 MINUTE WHERE id IN (?, ?)", o.getId(), other.getId());
        // two scheduler runs at the same moment, then a third one
        List<Future<Integer>> runs = atOnce(2, () -> orders.expireDue());
        runs.get(0).get();
        runs.get(1).get();
        orders.expireDue();

        assertEquals("EXPIRED", status(o.getId()));
        assertEquals("EXPIRED", status(other.getId()));
        assertEquals(0, sold(cat), "each order's seats released exactly once");
        // an expired order cannot be paid any more
        assertThrows(BusinessRuleException.class, () -> orders.confirmManual(o.getId(), HOME, director.getId(),
                PaymentMethod.CASH, "LATE-1", "127.0.0.1"));
    }

    // ===================================================================== anti-scalping

    @Test
    void antiScalpingLimitsPerOrderAndPerPhone() {
        int fx = futureFixture();
        int cat = category(fx, "VIP", "500.00", 100);
        String phone = newPhone();
        assertThrows(BusinessRuleException.class, () -> orders.placeOrder(fx, form(cat, 7, phone), "127.0.0.1"),
                "more than 6 in one order");
        orders.placeOrder(fx, form(cat, 6, phone), "127.0.0.1");
        // 09... is the same number as +2519...
        orders.placeOrder(fx, form(cat, 4, "09" + phone.substring(5)), "127.0.0.1");
        assertThrows(BusinessRuleException.class, () -> orders.placeOrder(fx, form(cat, 1, phone), "127.0.0.1"),
                "more than 10 for one phone and fixture");
        assertThrows(BusinessRuleException.class, () -> orders.placeOrder(fx, form(cat, 1, "+44 20 7946 0000"), "127.0.0.1"),
                "not an Ethiopian mobile number");
        assertEquals(10, sold(cat));
    }

    // ===================================================================== scanning

    @Test
    void scanningAtTheGates() throws Exception {
        LocalDateTime now = LocalDateTime.now(clock);
        assumeTrue(now.getHour() < 23 || now.getMinute() < 45, "needs a kick-off later today");
        int today = fixture(LocalDate.now(clock).atTime(23, 59));
        int cat = category(today, "Open", "100.00", 100);
        TicketOrder o = buyAndPay(today, cat, 3);
        assertEquals("PAID", status(o.getId()));
        List<Ticket> t = tickets.findByOrder(o.getId());
        assertEquals(3, t.size());

        // valid -> USED, second scan refused with the time and gate
        TicketScanService.ScanResult first = scans.scan(gate, "Gate A", codes.qrText(t.get(0).getTicketCode()), "10.0.0.1");
        assertEquals(Outcome.VALID, first.outcome());
        assertEquals("Open", first.category());
        TicketScanService.ScanResult again = scans.scan(gate, "Gate B", codes.qrText(t.get(0).getTicketCode()), "10.0.0.2");
        assertEquals(Outcome.ALREADY_USED, again.outcome());
        assertEquals("Gate A", again.usedGate());
        assertNotNull(again.usedAt());

        // two gates scan the same ticket at the same moment: only one lets it in
        String qr = codes.qrText(t.get(1).getTicketCode());
        List<Future<Outcome>> both = atOnce(2, () -> scans.scan(gate, "Gate " + Thread.currentThread().getId(), qr, "10.0.0.3").outcome());
        int valid = 0;
        for (Future<Outcome> r : both) {
            Outcome out = r.get();
            assertTrue(out == Outcome.VALID || out == Outcome.ALREADY_USED, out.name());
            valid += out == Outcome.VALID ? 1 : 0;
        }
        assertEquals(1, valid);

        // forged or edited QR codes are refused without a database hit
        String good = codes.qrText(t.get(2).getTicketCode());
        String badSignature = good.substring(0, good.length() - 2) + (good.endsWith("AA") ? "BB" : "AA");
        assertEquals(Outcome.FAKE, scans.scan(gate, "Gate A", badSignature, "10.0.0.4").outcome());
        String otherCode = codes.newTicketCode();
        String editedCode = "EPLT1." + otherCode + good.substring(good.lastIndexOf('.'));
        assertEquals(Outcome.FAKE, scans.scan(gate, "Gate A", editedCode, "10.0.0.4").outcome());
        assertEquals(Outcome.FAKE, scans.scan(gate, "Gate A", codes.qrText(otherCode), "10.0.0.4").outcome(),
                "correctly signed but not a sold ticket");
        assertEquals(Outcome.FAKE, scans.scan(gate, "Gate A", "hello", "10.0.0.4").outcome());

        // another club's gate: wrong match; a ticket of another day: wrong day
        assertEquals(Outcome.WRONG_MATCH, scans.scan(otherClubGate, "Gate 1", good, "10.0.0.5").outcome());
        int future = futureFixture();
        int futureCat = category(future, "Open", "100.00", 10);
        TicketOrder f = buyAndPay(future, futureCat, 1);
        String futureQr = codes.qrText(tickets.findByOrder(f.getId()).get(0).getTicketCode());
        assertEquals(Outcome.WRONG_DAY, scans.scan(gate, "Gate A", futureQr, "10.0.0.6").outcome());

        // the hand-typed code (groups of four) works too; still once only
        String typed = et.epl.service.ticket.TicketPdfWriter.grouped(t.get(2).getTicketCode()).toUpperCase();
        assertEquals(Outcome.VALID, scans.scan(gate, "Gate A", typed, "10.0.0.7").outcome());
        assertEquals(3, tickets.scannedCount(today));
        assertEquals(3, scans.today(gate).scanned());
    }

    // ===================================================================== settlement

    @Test
    void settlementOnceWithStadiumShareIncomeExpenseAndAttendance() throws Exception {
        int fx = futureFixture();
        int vip = category(fx, "VIP", "500.00", 20);
        int open = category(fx, "Open", "150.00", 100);
        TicketOrder a = buyAndPay(fx, open, 2);   // 300
        buyAndPay(fx, vip, 1);                     // 500
        buy(fx, open, 4);                          // waiting: not counted
        // one ticket entered (scanning itself is tested above)
        asRoot("UPDATE tickets SET status = 'USED', scanned_at = NOW() WHERE id = ?", tickets.findByOrder(a.getId()).get(0).getId());

        assertThrows(BusinessRuleException.class, () -> sales.settle(director, fx, "127.0.0.1"), "not played yet");
        jdbc.update("UPDATE fixtures SET status = 'PLAYED', home_score = 1, away_score = 0, match_date = NOW() - INTERVAL 1 DAY "
                + "WHERE id = ?", fx);

        TicketSalesService.SettlementResult r = sales.settle(director, fx, "127.0.0.1");
        assertEquals(new BigDecimal("800.00"), r.settlement().getGrossAmount());
        assertEquals(new BigDecimal("80.00"), r.settlement().getStadiumShare());   // 10 % of Fasiledes Stadium
        assertEquals(new BigDecimal("720.00"), r.settlement().getNetAmount());
        assertEquals(3, r.settlement().getTicketsSold());
        assertEquals(1, r.settlement().getTicketsScanned());

        assertEquals(0, new BigDecimal("800.00").compareTo(jdbc.queryForObject(
                "SELECT amount FROM incomes WHERE source = 'TICKETS' AND club_id = ? AND reference = ?", BigDecimal.class,
                HOME, TicketSalesService.incomeReference(fx))));
        assertEquals("PENDING", jdbc.queryForObject("SELECT status FROM expenses WHERE id = ?", String.class,
                r.stadiumExpense().getId()));
        assertEquals("STADIUM", jdbc.queryForObject("SELECT category FROM expenses WHERE id = ?", String.class,
                r.stadiumExpense().getId()));
        assertEquals(0, new BigDecimal("80.00").compareTo(r.stadiumExpense().getAmount()));
        assertEquals(1, jdbc.queryForObject("SELECT attendance FROM fixtures WHERE id = ?", Integer.class, fx));

        assertThrows(BusinessRuleException.class, () -> sales.settle(director, fx, "127.0.0.1"), "only once");
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM ticket_settlements WHERE fixture_id = ?", Integer.class, fx));
        assertTrue(alertService.current().stream().noneMatch(al -> al.key().equals("TICKET_UNSETTLED:fx" + fx)));
        assertTrue(alertService.current().stream().noneMatch(al -> al.key().equals("TICKET_INCOME_MISMATCH:fx" + fx)));
    }

    // ===================================================================== postponed

    @Test
    void postponedFixtureCancelsAndRefundsTheOrders() {
        int fx = futureFixture();
        int cat = category(fx, "Open", "100.00", 50);
        TicketOrder paid = buyAndPay(fx, cat, 2);
        TicketOrder waiting = buy(fx, cat, 3);
        assertEquals(5, sold(cat));

        fixtureService.postpone(fx, "Heavy rain", 1, "127.0.0.1");

        assertEquals("REFUNDED", status(paid.getId()));
        assertEquals("CANCELLED", status(waiting.getId()));
        assertEquals(0, sold(cat));
        assertTrue(tickets.findByOrder(paid.getId()).stream().allMatch(t -> t.getStatus().name().equals("CANCELLED")));
        assertFalse(jdbc.queryForObject("SELECT ticket_sales_open FROM fixtures WHERE id = ?", Boolean.class, fx));
        TicketSalesService.FixtureSales s = sales.fixtureSales(HOME, fx);
        assertEquals(1, s.refunds().size());
        assertEquals(paid.getId(), s.refunds().get(0).getId());
    }

    // ===================================================================== alerts on real data

    @Test
    void unsettledPlayedFixtureRaisesAnAlert() {
        int fx = fixture(LocalDateTime.now(clock).minusDays(5).withNano(0));
        jdbc.update("UPDATE fixtures SET status = 'PLAYED', home_score = 0, away_score = 0, ticket_sales_open = FALSE WHERE id = ?", fx);
        int cat = category(fx, "Open", "100.00", 10);
        insert("INSERT INTO ticket_orders (order_code, fixture_id, category_id, buyer_name, buyer_phone, quantity, total, status, "
                + "payment_method, created_at, expires_at, paid_at) VALUES (?, ?, ?, 'Fan', ?, 1, 100.00, 'PAID', 'CASH', "
                + "NOW() - INTERVAL 6 DAY, NOW() - INTERVAL 6 DAY, NOW() - INTERVAL 6 DAY)",
                codes.newOrderCode(), fx, cat, newPhone());
        List<Alert> alerts = alertService.current();
        assertTrue(alerts.stream().anyMatch(a -> a.key().equals("TICKET_UNSETTLED:fx" + fx)));
    }
}
