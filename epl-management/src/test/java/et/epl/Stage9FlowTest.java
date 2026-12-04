package et.epl;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stage 9 against the real database (schema.sql + migrations v2-v6). Rolled back after each test.
 * Data used: away fixture 5 (at Ethiopian Coffee, Addis Ababa), ACTIVE players 1, 2, 4, INJURED player 3,
 * manager1 = user 5, manager2 = user 4, director1 = user 3. Per diem: player 500, staff 700 per day.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Stage9FlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

    private final String today = LocalDate.now().toString();

    private MockHttpSession login(String user) throws Exception {
        MvcResult r = mvc.perform(formLogin("/login").user(user).password("1234")).andReturn();
        return (MockHttpSession) r.getRequest().getSession(false);
    }

    /** 12/12 - 14/12 (3 days); players 1, 2, 4 + staff 5, 4; hotels 40,000 (selected) / 35,000; buses 20,000 (selected) / 25,000. */
    private MockHttpServletRequestBuilder trip(MockHttpSession s, String action) {
        return post("/manager/travel").session(s).with(csrf()).param("action", action)
                .param("fixtureId", "5").param("departureDate", "2026-12-12").param("returnDate", "2026-12-14")
                .param("playerIds", "1", "2", "4").param("staffIds", "5", "4")
                .param("hotels[0].hotelName", "Skylight").param("hotels[0].nights", "2").param("hotels[0].rooms", "4")
                .param("hotels[0].cost", "40000")
                .param("hotels[1].hotelName", "Budget Inn").param("hotels[1].nights", "2").param("hotels[1].rooms", "4")
                .param("hotels[1].cost", "35000")
                .param("transports[0].type", "BUS").param("transports[0].provider", "Selam Bus").param("transports[0].cost", "20000")
                .param("transports[1].type", "BUS").param("transports[1].provider", "Sky Bus").param("transports[1].cost", "25000")
                .param("selectedHotel", "0").param("selectedTransport", "0");
    }

    private void flush() {
        em.flush();
        em.clear();
    }

    @Test
    void pagesRender() throws Exception {
        MockHttpSession manager = login("manager1");
        for (String url : List.of("/manager/travel", "/manager/travel?status=PENDING&season=2026/27", "/manager/travel/new",
                "/manager/nutrition", "/manager/nutrition?week=2026-11-02", "/manager/inventory",
                "/manager/inventory?type=ISSUED&from=2026-01-01&to=2026-12-31", "/manager/dashboard",
                "/manager/expense-requests?category=TRAVEL&amount=1500&description=Extra")) {
            mvc.perform(get(url).session(manager)).andExpect(status().isOk());
        }
        mvc.perform(get("/manager/inventory").session(manager)).andExpect(content().string(containsString("LOW STOCK")));
        MockHttpSession director = login("director1");
        mvc.perform(get("/director/trip-approvals").session(director)).andExpect(status().isOk())
                .andExpect(content().string(containsString("No trips are waiting")));
        mvc.perform(get("/director/dashboard").session(director)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Trips to approve")));
        mvc.perform(get("/manager/travel").session(director)).andExpect(status().isForbidden());
        mvc.perform(get("/director/trip-approvals").session(manager)).andExpect(status().isForbidden());
    }

    @Test
    void tripFromRequestToOverBudgetCompletion() throws Exception {
        MockHttpSession manager = login("manager1");

        // preview shows the breakdown: 40,000 + 20,000 + (3 x 500 x 3 + 2 x 700 x 3 = 8,700) = 68,700
        mvc.perform(trip(manager, "preview").param("justification", "Budget Inn has no rooms on the 13th"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("ETB 68,700")));

        // Skylight is not the cheapest: without a justification the request is refused
        mvc.perform(trip(manager, "submit")).andExpect(redirectedUrl("/manager/travel/new"))
                .andExpect(flash().attribute("errorMessage", containsString("justification")));

        // injured player 3 cannot travel
        mvc.perform(trip(manager, "submit").param("playerIds", "3").param("justification", "x"))
                .andExpect(flash().attribute("errorMessage", containsString("INJURED")));

        MvcResult created = mvc.perform(trip(manager, "submit").param("justification", "Budget Inn has no rooms on the 13th"))
                .andExpect(status().is3xxRedirection()).andReturn();
        String location = created.getResponse().getRedirectedUrl();
        int tripId = Integer.parseInt(location.substring(location.lastIndexOf('/') + 1));
        flush();
        Map<String, Object> t = jdbc.queryForMap("SELECT * FROM trips WHERE id = ?", tripId);
        assertEquals("PENDING", t.get("status"));
        assertEquals("Addis Ababa", t.get("destination"));
        assertEquals(0, new BigDecimal("68700").compareTo((BigDecimal) t.get("planned_total")));
        assertEquals(5, t.get("travelling_count"));
        assertEquals(5, jdbc.queryForObject("SELECT COUNT(*) FROM per_diems WHERE trip_id = ? AND days = 3", Integer.class, tripId));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM hotel_bookings WHERE trip_id = ?", Integer.class, tripId));

        // the manager cannot approve; the director sees the trip and approves it
        mvc.perform(post("/director/trip-approvals/" + tripId + "/approve").session(manager).with(csrf()))
                .andExpect(status().isForbidden());
        MockHttpSession director = login("director1");
        mvc.perform(get("/director/trip-approvals").session(director))
                .andExpect(content().string(containsString("Budget Inn has no rooms")))
                .andExpect(content().string(containsString("cheapest")));
        mvc.perform(post("/director/trip-approvals/" + tripId + "/reject").session(director).with(csrf()).param("reason", ""))
                .andExpect(flash().attribute("errorMessage", containsString("Reject")));
        mvc.perform(post("/director/trip-approvals/" + tripId + "/approve").session(director).with(csrf()))
                .andExpect(flash().attribute("successMessage", containsString("approved")));
        mvc.perform(post("/director/trip-approvals/" + tripId + "/approve").session(director).with(csrf()))
                .andExpect(flash().attribute("errorMessage", containsString("PENDING")));
        flush();

        assertEquals("APPROVED", jdbc.queryForObject("SELECT status FROM trips WHERE id = ?", String.class, tripId));
        assertEquals("BOOKED", jdbc.queryForObject("SELECT status FROM hotel_bookings WHERE trip_id = ? AND is_selected", String.class, tripId));
        assertEquals("CANCELLED", jdbc.queryForObject("SELECT status FROM hotel_bookings WHERE trip_id = ? AND NOT is_selected", String.class, tripId));
        assertEquals("BOOKED", jdbc.queryForObject("SELECT status FROM transport_bookings WHERE trip_id = ? AND is_selected", String.class, tripId));
        List<Map<String, Object>> expenses = jdbc.queryForList("SELECT id, category, amount, status, requested_by, approved_by "
                + "FROM expenses WHERE trip_id = ? ORDER BY category", tripId);
        assertEquals(3, expenses.size());
        BigDecimal sum = BigDecimal.ZERO;
        for (Map<String, Object> e : expenses) {
            assertEquals("APPROVED", e.get("status"));
            assertEquals(5, e.get("requested_by"));
            assertEquals(3, e.get("approved_by"));
            sum = sum.add((BigDecimal) e.get("amount"));
        }
        assertEquals(0, new BigDecimal("68700").compareTo(sum));
        assertEquals(0, new BigDecimal("8700").compareTo(jdbc.queryForObject(
                "SELECT amount FROM expenses WHERE trip_id = ? AND category = 'TRAVEL'", BigDecimal.class, tripId)));

        mvc.perform(get("/manager/travel/" + tripId).session(manager)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Complete the trip")))
                .andExpect(content().string(containsString("Mark paid")));

        // paying the HOTEL expense marks the hotel booking PAID
        Integer hotelExpense = jdbc.queryForObject("SELECT id FROM expenses WHERE trip_id = ? AND category = 'HOTEL'", Integer.class, tripId);
        mvc.perform(multipart("/director/expenses/" + hotelExpense + "/paid").session(director).with(csrf())
                .param("paidDate", today).param("paymentReference", "CBE-HOTEL-1")).andExpect(status().is3xxRedirection());
        flush();
        assertEquals("PAID", jdbc.queryForObject("SELECT status FROM expenses WHERE id = ?", String.class, hotelExpense));
        assertEquals("PAID", jdbc.queryForObject("SELECT status FROM hotel_bookings WHERE trip_id = ? AND is_selected", String.class, tripId));
        assertEquals("BOOKED", jdbc.queryForObject("SELECT status FROM transport_bookings WHERE trip_id = ? AND is_selected", String.class, tripId));

        // per diems: pay player 1's, once
        Integer perDiem = jdbc.queryForObject("SELECT id FROM per_diems WHERE trip_id = ? AND player_id = 1", Integer.class, tripId);
        mvc.perform(post("/manager/travel/" + tripId + "/per-diems/" + perDiem + "/pay").session(manager).with(csrf()).param("paidDate", today))
                .andExpect(flash().attribute("successMessage", containsString("paid")));
        mvc.perform(post("/manager/travel/" + tripId + "/per-diems/" + perDiem + "/pay").session(manager).with(csrf()).param("paidDate", today))
                .andExpect(flash().attribute("errorMessage", containsString("already paid")));
        // player1 sees his own per diem
        mvc.perform(get("/player/payments").session(login("player1"))).andExpect(status().isOk())
                .andExpect(content().string(containsString("Per diem (away trips)")))
                .andExpect(content().string(containsString("ETB 1,500")));

        // complete: 50,000 + 25,000 + 8,700 = 83,700 > 68,700 x 1.10 = 75,570 -> over budget, explanation required
        MockMultipartFile hotelReceipt = new MockMultipartFile("hotelReceipt", "hotel.pdf", "application/pdf", "%PDF-1.4 h".getBytes());
        MockMultipartFile busReceipt = new MockMultipartFile("transportReceipt", "bus.pdf", "application/pdf", "%PDF-1.4 b".getBytes());
        mvc.perform(multipart("/manager/travel/" + tripId + "/complete").file(hotelReceipt).file(busReceipt).session(manager).with(csrf())
                        .param("actualHotelCost", "50000").param("actualTransportCost", "25000"))
                .andExpect(flash().attribute("errorMessage", containsString("explanation is required")));
        mvc.perform(multipart("/manager/travel/" + tripId + "/complete").file(hotelReceipt).file(busReceipt).session(manager).with(csrf())
                        .param("actualHotelCost", "50000").param("actualTransportCost", "25000")
                        .param("explanation", "Match moved one day, an extra night was needed"))
                .andExpect(flash().attribute("warningMessage", containsString("OVER BUDGET")))
                .andExpect(flash().attribute("extraAmount", new BigDecimal("15000.00")));
        flush();
        Map<String, Object> done = jdbc.queryForMap("SELECT status, actual_total, completion_note FROM trips WHERE id = ?", tripId);
        assertEquals("COMPLETED", done.get("status"));
        assertEquals(0, new BigDecimal("83700").compareTo((BigDecimal) done.get("actual_total")));
        assertTrue(jdbc.queryForObject("SELECT receipt_url FROM hotel_bookings WHERE trip_id = ? AND is_selected", String.class, tripId)
                .startsWith("receipts/"));
        mvc.perform(get("/manager/travel/" + tripId).session(manager)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Over budget")));

        // audit: create, approve, 3 expenses, per diem, completion
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE table_name = 'trips' AND record_id = ?",
                Integer.class, tripId) >= 3);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE table_name = 'per_diems' AND record_id = ?",
                Integer.class, perDiem));

        // report and dashboard
        mvc.perform(post("/director/reports").session(director).with(csrf()).param("type", "TRAVEL")
                .param("period", "SEASON").param("season", "2026/27").param("format", "PDF")).andExpect(status().isOk());
        mvc.perform(get("/director/dashboard").session(director))
                .andExpect(content().string(containsString("1 trip(s) over budget")));
    }

    @Test
    void requesterCannotApproveEvenAsDirectorAtDatabaseLevel() {
        // the CHECK of schema.sql: approved_by <> requested_by
        jdbc.update("INSERT INTO trips (club_id, destination, departure_date, return_date, requested_by, status) "
                + "VALUES (1, 'Test', '2027-01-01', '2027-01-02', 3, 'PENDING')");
        Integer id = jdbc.queryForObject("SELECT MAX(id) FROM trips", Integer.class);
        try {
            jdbc.update("UPDATE trips SET status = 'APPROVED', approved_by = 3 WHERE id = ?", id);
            throw new AssertionError("the database accepted a self-approval");
        } catch (org.springframework.dao.DataAccessException expected) {
            // refused by MySQL
        }
    }

    @Test
    void inventoryIssueReturnAndStockCheck() throws Exception {
        MockHttpSession manager = login("manager1");
        // 18 match balls (item 1)
        mvc.perform(post("/manager/inventory/movements").session(manager).with(csrf()).param("itemId", "1")
                        .param("type", "ISSUED").param("quantity", "19").param("person", "P1"))
                .andExpect(flash().attribute("errorMessage", containsString("Not enough in stock")));
        mvc.perform(post("/manager/inventory/movements").session(manager).with(csrf()).param("itemId", "1")
                        .param("type", "ISSUED").param("quantity", "3").param("person", "P1"))
                .andExpect(flash().attribute("successMessage", containsString("ISSUED")));
        mvc.perform(post("/manager/inventory/movements").session(manager).with(csrf()).param("itemId", "1")
                        .param("type", "RETURNED").param("quantity", "4").param("person", "P1"))
                .andExpect(flash().attribute("errorMessage", containsString("holds only 3")));
        mvc.perform(post("/manager/inventory/movements").session(manager).with(csrf()).param("itemId", "1")
                        .param("type", "RETURNED").param("quantity", "2").param("person", "P1"))
                .andExpect(flash().attribute("successMessage", containsString("RETURNED")));
        mvc.perform(post("/manager/inventory/movements").session(manager).with(csrf()).param("itemId", "1")
                        .param("type", "LOST").param("quantity", "1"))
                .andExpect(flash().attribute("errorMessage", containsString("reason")));
        flush();
        assertEquals(17, jdbc.queryForObject("SELECT quantity FROM inventory_items WHERE id = 1", Integer.class));
        mvc.perform(get("/manager/inventory").session(manager))
                .andExpect(content().string(containsString("Abel Tesfaye")));   // who has what: Abel holds 1

        // stock check: 15 counted, 17 in the system -> LOST 2 "Stock check difference"
        mvc.perform(post("/manager/inventory/stock-check").session(manager).with(csrf()).param("itemId", "1").param("counted", "15"))
                .andExpect(flash().attribute("successMessage", containsString("LOST")));
        flush();
        assertEquals(15, jdbc.queryForObject("SELECT quantity FROM inventory_items WHERE id = 1", Integer.class));
        Map<String, Object> m = jdbc.queryForMap("SELECT type, quantity, reason FROM stock_movements WHERE item_id = 1 ORDER BY id DESC LIMIT 1");
        assertEquals("LOST", m.get("type"));
        assertEquals(2, m.get("quantity"));
        assertEquals("Stock check difference", m.get("reason"));
        // stock = start + IN + RETURNED - ISSUED - LOST
        assertEquals(15, jdbc.queryForObject("SELECT 18 + COALESCE(SUM(CASE WHEN type IN ('IN','RETURNED') THEN quantity "
                + "ELSE -quantity END), 0) FROM stock_movements WHERE item_id = 1", Integer.class));

        // purchase request -> PENDING EQUIPMENT expense
        mvc.perform(post("/manager/inventory/purchase").session(manager).with(csrf()).param("itemId", "1")
                        .param("quantity", "10").param("amount", "25000"))
                .andExpect(flash().attribute("successMessage", containsString("PENDING")));
        flush();
        assertEquals("PENDING", jdbc.queryForObject("SELECT status FROM expenses WHERE category = 'EQUIPMENT' "
                + "AND description LIKE 'Purchase: 10 x Match balls%'", String.class));
    }

    @Test
    void nutritionWeekAndFoodBudgetOnlyOnce() throws Exception {
        MockHttpSession manager = login("manager1");
        String monday = LocalDate.now().with(java.time.DayOfWeek.MONDAY).toString();
        MockHttpServletRequestBuilder save = post("/manager/nutrition").session(manager).with(csrf()).param("weekStart", monday);
        String[] days = {"MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"};
        for (int i = 0; i < 7; i++) {
            save.param("days[" + i + "].day", days[i]).param("days[" + i + "].breakfast", "Firfir")
                    .param("days[" + i + "].lunch", "Shiro").param("days[" + i + "].dinner", "Tibs")
                    .param("days[" + i + "].costPerPlayer", "400");
        }
        mvc.perform(save).andExpect(flash().attribute("successMessage", containsString("saved")));
        // ACTIVE + INJURED players of club 1 = 21 (4 + 17 of migration_v8); 7 x 400 x 21 = 58,800
        mvc.perform(get("/manager/nutrition").session(manager)).andExpect(content().string(containsString("ETB 58,800")));
        mvc.perform(post("/manager/nutrition/request").session(manager).with(csrf()).param("week", monday).param("notes", "Fasting"))
                .andExpect(flash().attribute("successMessage", containsString("ETB 58,800")));
        mvc.perform(post("/manager/nutrition/request").session(manager).with(csrf()).param("week", monday))
                .andExpect(flash().attribute("errorMessage", containsString("already requested")));
        flush();
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM expenses WHERE category = 'NUTRITION' AND status = 'PENDING' "
                + "AND description LIKE 'Food budget week of %Fasting'", Integer.class));
        // a past week cannot be changed
        mvc.perform(post("/manager/nutrition/copy").session(manager).with(csrf()).param("week", "2026-01-05"))
                .andExpect(flash().attribute("errorMessage", containsString("past week")));
    }
}
