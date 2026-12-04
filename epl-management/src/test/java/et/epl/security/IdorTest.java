package et.epl.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * IDOR (insecure direct object reference): a director / manager of club A (Saint George, id 1) changes the id in the
 * URL or form to a record of club B (id 2). Every request must answer 403 and change NOTHING.
 * Club B's records are created in the test transaction (rolled back afterwards).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class IdorTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    int player;
    int contract;
    int expense;
    int wage;
    int trip;
    int item;
    int transfer;
    int income;

    /** Copies one row of club A as a row of club B (other column values overridden), returns the new id. */
    private int copy(String table, int fromId, Map<String, Object> overrides) {
        List<String> cols = jdbc.queryForList("SELECT column_name FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = ? AND column_name <> 'id' AND extra NOT LIKE '%GENERATED%' ORDER BY ordinal_position",
                String.class, table);
        List<String> select = new ArrayList<>();
        List<Object> args = new ArrayList<>();
        for (String c : cols) {
            if (overrides.containsKey(c)) {
                select.add("?");
                args.add(overrides.get(c));
            } else {
                select.add("`" + c + "`");
            }
        }
        args.add(fromId);
        String sql = "INSERT INTO " + table + " (`" + String.join("`,`", cols) + "`) SELECT " + String.join(",", select)
                + " FROM " + table + " WHERE id = ?";
        return insert(sql, args.toArray());
    }

    private int insert(String sql, Object... args) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, keys);
        return keys.getKey().intValue();
    }

    @BeforeEach
    void clubBRecords() {
        player = jdbc.queryForObject("SELECT MIN(id) FROM players WHERE club_id = 2 AND status = 'ACTIVE'", Integer.class);
        contract = jdbc.queryForObject("SELECT MIN(id) FROM contracts WHERE club_id = 2", Integer.class);
        income = jdbc.queryForObject("SELECT MIN(id) FROM incomes WHERE club_id = 2", Integer.class);
        int director2 = jdbc.queryForObject("SELECT id FROM users WHERE username = 'director2'", Integer.class);
        expense = copy("expenses", jdbc.queryForObject("SELECT MIN(id) FROM expenses WHERE status = 'PENDING'", Integer.class),
                Map.of("club_id", 2, "requested_by", director2, "receipt_url", "private/receipts/none.pdf"));
        wage = copy("wage_payments", jdbc.queryForObject("SELECT MIN(id) FROM wage_payments WHERE status IN ('UNPAID','PARTIAL')",
                Integer.class), Map.of("contract_id", contract, "month", "2030-01-01"));
        item = copy("inventory_items", jdbc.queryForObject("SELECT MIN(id) FROM inventory_items WHERE club_id = 1", Integer.class),
                Map.of("club_id", 2, "item_name", "Club B balls"));
        trip = insert("INSERT INTO trips (club_id, destination, departure_date, return_date, requested_by, status, planned_total, "
                + "travelling_count) VALUES (2, 'Hawassa', '2030-02-01', '2030-02-03', ?, 'PENDING', 100000, 20)", director2);
        transfer = insert("INSERT INTO transfers (player_id, from_club_id, to_club_id, fee, transfer_date, status, seller_decision, "
                + "requested_by) VALUES (?, 2, 3, 500000, '2030-01-15', 'AWAITING_SELLER', 'PENDING', ?)", player, director2);
    }

    private MockHttpSession login(String user) throws Exception {
        return (MockHttpSession) mvc.perform(formLogin("/login").user(user).password("1234")).andReturn().getRequest().getSession(false);
    }

    private void expect403(List<? extends AbstractMockHttpServletRequestBuilder<?>> requests, MockHttpSession session) throws Exception {
        List<String> problems = new ArrayList<>();
        for (AbstractMockHttpServletRequestBuilder<?> r : requests) {
            var result = mvc.perform(r.session(session)).andReturn();
            int st = result.getResponse().getStatus();
            if (st != 403) {
                problems.add(result.getRequest().getMethod() + " " + result.getRequest().getRequestURI() + " -> " + st
                        + (result.getResponse().getRedirectedUrl() == null ? "" : " " + result.getResponse().getRedirectedUrl()));
            }
        }
        assertTrue(problems.isEmpty(), "not refused with 403:\n" + String.join("\n", problems));
    }

    private static MockMultipartFile png() {
        byte[] b = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 0x0d, 'I', 'H', 'D', 'R'};
        return new MockMultipartFile("photo", "p.png", "image/png", b);
    }

    @Test
    void directorOfClubACannotTouchClubB() throws Exception {
        String before = state();
        expect403(List.<AbstractMockHttpServletRequestBuilder<?>>of(
                // players
                multipart("/director/squad/" + player + "/photo").file(png()).with(csrf()),
                post("/director/contracts/new").with(csrf()).param("playerId", "" + player).param("startDate", "2030-01-01")
                        .param("endDate", "2031-01-01").param("monthlyWage", "1000"),
                // contracts
                get("/director/contracts/" + contract),
                // expenses
                post("/director/expenses/" + expense + "/approve").with(csrf()),
                post("/director/expenses/" + expense + "/reject").with(csrf()).param("reason", "IDOR test reason"),
                post("/director/expenses/" + expense + "/paid").with(csrf()).param("paymentReference", "X1")
                        .param("paidDate", java.time.LocalDate.now().toString()),
                get("/expenses/" + expense + "/receipt"),
                // wages
                get("/director/wages/" + wage + "/pay"),
                post("/director/wages/" + wage + "/pay").with(csrf()).param("amount", "1000").param("method", "BANK")
                        .param("paymentDate", java.time.LocalDate.now().toString()),
                // income
                get("/director/income/" + income + "/reverse"),
                post("/director/income/" + income + "/reverse").with(csrf()).param("reason", "IDOR test reason"),
                // trips
                post("/director/trip-approvals/" + trip + "/approve").with(csrf()),
                post("/director/trip-approvals/" + trip + "/reject").with(csrf()).param("reason", "IDOR test reason"),
                // transfers
                get("/market/transfers/" + transfer),
                post("/market/transfers/" + transfer + "/seller-decision").with(csrf()).param("accept", "true"),
                post("/market/transfers/" + transfer + "/cancel").with(csrf())
        ), login("director1"));
        assertEquals(before, state(), "a refused request changed data");
    }

    @Test
    void managerOfClubACannotTouchClubB() throws Exception {
        String before = state();
        expect403(List.<AbstractMockHttpServletRequestBuilder<?>>of(
                multipart("/manager/squad/" + player + "/photo").file(png()).with(csrf()),
                get("/manager/travel/" + trip),
                post("/manager/travel/" + trip + "/complete").with(csrf()).param("actualHotelCost", "1")
                        .param("actualTransportCost", "1"),
                // inventory
                post("/manager/inventory/movements").with(csrf()).param("itemId", "" + item).param("type", "ISSUED")
                        .param("quantity", "1").param("person", "x").param("reason", "IDOR test"),
                post("/manager/inventory/stock-check").with(csrf()).param("itemId", "" + item).param("counted", "0"),
                post("/manager/inventory/purchase").with(csrf()).param("itemId", "" + item).param("quantity", "1")
                        .param("amount", "100")
        ), login("manager1"));
        assertEquals(before, state(), "a refused request changed data");
    }

    /** Everything an IDOR request could change, as one string. */
    private String state() {
        return jdbc.queryForList("SELECT (SELECT status FROM expenses WHERE id = ?) e, (SELECT amount_paid FROM wage_payments WHERE id = ?) w, "
                + "(SELECT status FROM trips WHERE id = ?) t, (SELECT quantity FROM inventory_items WHERE id = ?) i, "
                + "(SELECT status FROM transfers WHERE id = ?) tr, (SELECT photo_url FROM players WHERE id = ?) p, "
                + "(SELECT COUNT(*) FROM incomes) r, (SELECT COUNT(*) FROM contracts) c, (SELECT COUNT(*) FROM stock_movements) m, "
                + "(SELECT COUNT(*) FROM expenses) ex", expense, wage, trip, item, transfer, player).toString();
    }
}
