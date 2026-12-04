package et.epl;

import et.epl.service.BusinessRuleException;
import et.epl.service.ListingService;
import et.epl.service.TransferApprovalService;
import et.epl.security.UserPrincipal;
import et.epl.entity.enums.Role;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stage 10 against the real database (schema.sql + migrations v2-v7). Rolled back after each test.
 * Users: admin = 1, director1 = 3 (Saint George, club 1), manager1 = 5, director2 = 7 (Ethiopian Coffee, club 2),
 * director3 = 8 (Bahir Dar Kenema, club 3), player5 = 9 (Surafel Haile, player 5 of club 2, contract 5 until 30/06/2027).
 * The winter window (15/11/2026 - 31/01/2027) is open. Agent 1 is REGISTERED.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Stage10FlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired ListingService listingService;
    @Autowired TransferApprovalService approvalService;

    private MockHttpSession login(String user) throws Exception {
        MvcResult r = mvc.perform(formLogin("/login").user(user).password("1234")).andReturn();
        return (MockHttpSession) r.getRequest().getSession(false);
    }

    private void flush() {
        em.flush();
        em.clear();
    }

    private MockHttpServletRequestBuilder bid(MockHttpSession s, int listingId, String amount) {
        return post("/market/auction-room/" + listingId + "/bid").session(s).with(csrf()).param("amount", amount);
    }

    private int listPlayer(MockHttpSession director, int playerId, String price) throws Exception {
        mvc.perform(post("/market/listings").session(director).with(csrf()).param("playerId", String.valueOf(playerId))
                        .param("startingPrice", price).param("durationDays", "7"))
                .andExpect(status().is3xxRedirection()).andExpect(flash().attributeExists("successMessage"));
        return jdbc.queryForObject("SELECT MAX(id) FROM transfer_listings WHERE player_id = ? AND status = 'OPEN'",
                Integer.class, playerId);
    }

    /** the auction time is over (the scheduler would close it within 30 s) */
    private void endAuction(int listingId) {
        flush();
        jdbc.update("UPDATE transfer_listings SET start_time = NOW() - INTERVAL 7 DAY, end_time = NOW() - INTERVAL 1 MINUTE WHERE id = ?",
                listingId);
    }

    private MockHttpServletRequestBuilder terms(MockHttpSession s, int transferId, String agentId, String commission) {
        return post("/market/transfers/" + transferId + "/terms").session(s).with(csrf())
                .param("monthlyWage", "120000").param("startDate", "2027-01-01").param("endDate", "2029-06-30")
                .param("releaseClause", "5000000").param("agentId", agentId).param("agentCommission", commission);
    }

    @Test
    void pagesRender() throws Exception {
        MockHttpSession director = login("director1");
        for (String url : List.of("/market/transfer-market", "/market/transfer-market?position=FWD&minAge=18&maxAge=35&maxPrice=5000000&sort=price",
                "/market/transfer-market?sort=rating&club=3", "/market/auction-room/1", "/market/my-bids",
                "/market/transfer-history", "/market/transfer-history?season=2026/27&club=1", "/market/direct-transfer",
                "/director/dashboard")) {
            mvc.perform(get(url).session(director)).andExpect(status().isOk());
        }
        mvc.perform(get("/market/auction/1/status").session(director)).andExpect(status().isOk())
                .andExpect(jsonPath("$.listingId").value(1)).andExpect(jsonPath("$.serverTime").exists());

        MockHttpSession manager = login("manager1");
        mvc.perform(get("/market/transfer-market").session(manager)).andExpect(status().isOk());
        mvc.perform(get("/market/transfer-history").session(manager)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("Agent commissions"))));
        mvc.perform(bid(manager, 1, "900000")).andExpect(status().isForbidden());            // managers only watch
        mvc.perform(get("/market/direct-transfer").session(manager)).andExpect(status().isForbidden());

        MockHttpSession admin = login("admin");
        for (String url : List.of("/admin/transfer-approvals", "/admin/agents", "/admin/dashboard")) {
            mvc.perform(get(url).session(admin)).andExpect(status().isOk());
        }
        MockHttpSession player = login("player5");
        mvc.perform(get("/player/transfer-offers").session(player)).andExpect(status().isOk());
        mvc.perform(get("/player/dashboard").session(player)).andExpect(status().isOk());
        mvc.perform(get("/market/transfer-market").session(player)).andExpect(status().isForbidden());
    }

    @Test
    void auctionToApprovedTransfer() throws Exception {
        MockHttpSession seller = login("director2");
        MockHttpSession buyer = login("director1");
        MockHttpSession rival = login("director3");
        MockHttpSession admin = login("admin");

        // 1. listing: player 5 of club 2, starting 1,000,000, increment 10,000 (default)
        int listingId = listPlayer(seller, 5, "1000000");
        mvc.perform(post("/market/listings").session(seller).with(csrf()).param("playerId", "5")
                .param("startingPrice", "1000000").param("durationDays", "7"))
                .andExpect(flash().attribute("errorMessage", containsString("already")));   // listed twice
        mvc.perform(bid(seller, listingId, "1500000")).andExpect(flash().attribute("errorMessage", containsString("own club")));

        // 2. bids
        mvc.perform(bid(buyer, listingId, "1000000")).andExpect(flash().attributeExists("successMessage"));
        mvc.perform(bid(rival, listingId, "1005000")).andExpect(flash().attribute("errorMessage", containsString("1,010,000")));
        mvc.perform(bid(rival, listingId, "1200000")).andExpect(flash().attributeExists("successMessage"));
        mvc.perform(bid(buyer, listingId, "1300000")).andExpect(flash().attributeExists("successMessage"));
        flush();
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM bids WHERE listing_id = ?", Integer.class, listingId));
        mvc.perform(post("/market/listings/" + listingId + "/cancel").session(seller).with(csrf()).param("reason", "Changed our mind"))
                .andExpect(flash().attribute("errorMessage", containsString("cannot be cancelled")));   // no cancel after bids

        // 3. close: exactly one transfer, AWAITING_PLAYER, requested by director1 (user 3); a second run changes nothing
        endAuction(listingId);
        ListingService.CloseResult r = listingService.closeIfDue(listingId);
        assertTrue(r.closed());
        assertEquals(0, new BigDecimal("1300000").compareTo(r.fee()));
        assertFalse(listingService.closeIfDue(listingId).closed());
        flush();
        Map<String, Object> t = jdbc.queryForMap("SELECT * FROM transfers WHERE listing_id = ?", listingId);
        int transferId = ((Number) t.get("id")).intValue();
        assertEquals("AWAITING_PLAYER", t.get("status"));
        assertEquals(1, ((Number) t.get("to_club_id")).intValue());
        assertEquals(2, ((Number) t.get("from_club_id")).intValue());
        assertEquals(3, ((Number) t.get("requested_by")).intValue());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM transfers WHERE listing_id = ?", Integer.class, listingId));
        assertEquals("CLOSED", jdbc.queryForObject("SELECT status FROM transfer_listings WHERE id = ?", String.class, listingId));

        // 4. the league cannot approve yet (wrong status)
        UserPrincipal adminUser = new UserPrincipal(1, "admin", "x", "Admin", Role.ADMIN, null, null, null, true, true);
        assertThrows(BusinessRuleException.class, () -> approvalService.approve(transferId, adminUser, "ip"));

        // 5. terms: commission above 10% refused, suspended agent refused, then OK (100,000 = 7.7% -> warning only)
        mvc.perform(terms(buyer, transferId, "1", "200000")).andExpect(flash().attribute("errorMessage", containsString("10%")));
        mvc.perform(post("/admin/agents/1/suspend").session(admin).with(csrf())).andExpect(flash().attributeExists("successMessage"));
        mvc.perform(terms(buyer, transferId, "1", "100000")).andExpect(flash().attribute("errorMessage", containsString("suspended")));
        mvc.perform(post("/admin/agents/1/reactivate").session(admin).with(csrf())).andExpect(flash().attributeExists("successMessage"));
        mvc.perform(terms(rival, transferId, "", "0")).andExpect(status().isForbidden());    // not the buyer
        mvc.perform(terms(buyer, transferId, "1", "100000")).andExpect(flash().attributeExists("successMessage"));

        // 6. the player accepts -> PENDING
        MockHttpSession player = login("player5");
        mvc.perform(get("/player/transfer-offers").session(player)).andExpect(content().string(containsString("Saint George")));
        mvc.perform(post("/player/transfer-offers/" + transferId + "/decision").session(player).with(csrf()).param("accept", "true"))
                .andExpect(flash().attributeExists("successMessage"));
        flush();
        assertEquals("PENDING", jdbc.queryForObject("SELECT status FROM transfers WHERE id = ?", String.class, transferId));
        mvc.perform(get("/admin/transfer-approvals").session(admin)).andExpect(content().string(containsString("Commission")));

        // 7. the league approves
        mvc.perform(post("/admin/transfer-approvals/" + transferId + "/approve").session(admin).with(csrf()))
                .andExpect(flash().attributeExists("successMessage"));
        flush();
        assertEquals("APPROVED", jdbc.queryForObject("SELECT status FROM transfers WHERE id = ?", String.class, transferId));
        assertEquals(1, jdbc.queryForObject("SELECT approved_by FROM transfers WHERE id = ?", Integer.class, transferId));
        Map<String, Object> p = jdbc.queryForMap("SELECT club_id, status FROM players WHERE id = 5");
        assertEquals(1, ((Number) p.get("club_id")).intValue());
        assertEquals("ACTIVE", p.get("status"));
        assertEquals("TERMINATED", jdbc.queryForObject("SELECT status FROM contracts WHERE id = 5", String.class));
        Map<String, Object> c = jdbc.queryForMap("SELECT * FROM contracts WHERE player_id = 5 AND status = 'ACTIVE'");
        assertEquals(1, ((Number) c.get("club_id")).intValue());
        assertEquals(0, new BigDecimal("120000").compareTo((BigDecimal) c.get("monthly_wage")));
        assertEquals("2029-06-30", c.get("end_date").toString());
        assertEquals(1, jdbc.queryForObject("SELECT club_id FROM player_club_history WHERE player_id = 5 AND to_date IS NULL",
                Integer.class));
        assertEquals(0, new BigDecimal("1300000").compareTo(jdbc.queryForObject(
                "SELECT amount FROM incomes WHERE club_id = 2 AND source = 'TRANSFER' AND reference = ?", BigDecimal.class,
                "TRF-" + transferId)));
        List<Map<String, Object>> ex = jdbc.queryForList("SELECT category, amount, status, requested_by, approved_by FROM expenses "
                + "WHERE club_id = 1 AND category IN ('TRANSFER','AGENT_FEE') ORDER BY amount DESC");
        assertEquals(2, ex.size());
        assertEquals("TRANSFER", ex.get(0).get("category"));
        assertEquals(0, new BigDecimal("1300000").compareTo((BigDecimal) ex.get(0).get("amount")));
        assertEquals("AGENT_FEE", ex.get(1).get("category"));
        assertEquals(0, new BigDecimal("100000").compareTo((BigDecimal) ex.get(1).get("amount")));
        for (Map<String, Object> e : ex) {
            assertEquals("APPROVED", e.get("status"));
            assertEquals(3, ((Number) e.get("requested_by")).intValue());
            assertEquals(1, ((Number) e.get("approved_by")).intValue());
        }
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE table_name = 'transfers' AND record_id = ?",
                Integer.class, transferId) >= 4);

        // 8. approving twice / rejecting afterwards is refused
        assertThrows(BusinessRuleException.class, () -> approvalService.approve(transferId, adminUser, "ip"));
        mvc.perform(get("/market/transfer-history").session(buyer)).andExpect(content().string(containsString("Surafel")));
    }

    @Test
    void auctionWithoutBidsClosesUnsold() throws Exception {
        int listingId = listPlayer(login("director1"), 2, "500000");
        endAuction(listingId);
        ListingService.CloseResult r = listingService.closeIfDue(listingId);
        assertTrue(r.closed());
        assertNull(r.transferId());
        flush();
        assertEquals("CLOSED", jdbc.queryForObject("SELECT status FROM transfer_listings WHERE id = ?", String.class, listingId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM transfers WHERE listing_id = ?", Integer.class, listingId));
        assertEquals(1, jdbc.queryForObject("SELECT club_id FROM players WHERE id = 2", Integer.class));
    }

    @Test
    void auctionNotDueIsNotClosed() throws Exception {
        int listingId = listPlayer(login("director1"), 2, "500000");
        assertFalse(listingService.closeIfDue(listingId).closed());
        assertFalse(listingService.idsToClose().contains(listingId));
    }

    @Test
    void sellerCancelsWithoutBidsNeedsReason() throws Exception {
        MockHttpSession director = login("director1");
        int listingId = listPlayer(director, 2, "500000");
        mvc.perform(post("/market/listings/" + listingId + "/cancel").session(director).with(csrf()).param("reason", ""))
                .andExpect(flash().attributeExists("errorMessage"));
        mvc.perform(post("/market/listings/" + listingId + "/cancel").session(login("director2")).with(csrf())
                .param("reason", "Not my player")).andExpect(status().isForbidden());           // another club's listing
        mvc.perform(post("/market/listings/" + listingId + "/cancel").session(director).with(csrf()).param("reason", "Coach wants him"))
                .andExpect(flash().attributeExists("successMessage"));
        flush();
        assertEquals("CANCELLED", jdbc.queryForObject("SELECT status FROM transfer_listings WHERE id = ?", String.class, listingId));
    }

    @Test
    void directOfferNeedsSellerThenPlayerAndExplainsZeroFee() throws Exception {
        MockHttpSession buyer = login("director1");
        MockHttpSession seller = login("director2");
        MockHttpServletRequestBuilder offer = post("/market/direct-transfer").session(buyer).with(csrf())
                .param("playerId", "5").param("fee", "0")
                .param("monthlyWage", "100000").param("startDate", "2027-01-01").param("endDate", "2028-12-31");
        mvc.perform(offer).andExpect(flash().attribute("errorMessage", containsString("explanation")));
        mvc.perform(offer.param("feeExplanation", "Swap agreed with the player's club"))
                .andExpect(flash().attributeExists("successMessage"));
        flush();
        int id = jdbc.queryForObject("SELECT MAX(id) FROM transfers WHERE player_id = 5", Integer.class);
        assertEquals("AWAITING_SELLER", jdbc.queryForObject("SELECT status FROM transfers WHERE id = ?", String.class, id));
        // the player cannot answer before the seller
        mvc.perform(post("/player/transfer-offers/" + id + "/decision").session(login("player5")).with(csrf()).param("accept", "true"))
                .andExpect(flash().attributeExists("errorMessage"));
        mvc.perform(post("/market/transfers/" + id + "/seller-decision").session(seller).with(csrf()).param("accept", "true"))
                .andExpect(flash().attributeExists("successMessage"));
        flush();
        assertEquals("AWAITING_PLAYER", jdbc.queryForObject("SELECT status FROM transfers WHERE id = ?", String.class, id));
        mvc.perform(post("/player/transfer-offers/" + id + "/decision").session(login("player5")).with(csrf())
                .param("accept", "false").param("reason", "I want to stay"))
                .andExpect(flash().attributeExists("successMessage"));
        flush();
        assertEquals("REJECTED", jdbc.queryForObject("SELECT status FROM transfers WHERE id = ?", String.class, id));
        assertTrue(jdbc.queryForObject("SELECT rejection_reason FROM transfers WHERE id = ?", String.class, id).contains("I want to stay"));
    }
}
