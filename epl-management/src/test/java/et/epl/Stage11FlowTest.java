package et.epl;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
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

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stage 11 against the real database (schema.sql + migrations v2-v8). Rolled back after each test.
 * The test makes its own fixture (season 2099/00, yesterday): Saint George (club 1, home) vs Bahir Dar Kenema (club 3).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Stage11FlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

    private int fixtureId;
    private List<Integer> home;
    private List<Integer> away;

    private MockHttpSession login(String user) throws Exception {
        MvcResult r = mvc.perform(formLogin("/login").user(user).password("1234")).andReturn();
        return (MockHttpSession) r.getRequest().getSession(false);
    }

    private void flush() {
        em.flush();
        em.clear();
    }

    private List<Integer> activePlayers(int clubId) {
        return jdbc.queryForList("SELECT id FROM players WHERE club_id = ? AND status = 'ACTIVE' ORDER BY id LIMIT 12",
                Integer.class, clubId);
    }

    @BeforeEach
    void fixture() {
        LocalDateTime yesterday = LocalDateTime.now(ZoneId.of("Africa/Addis_Ababa")).minusDays(1).withHour(16).withMinute(0)
                .withSecond(0).withNano(0);
        jdbc.update("INSERT INTO fixtures (season, week, home_club_id, away_club_id, stadium_id, match_date, status) "
                + "SELECT '2099/00', 1, 1, 3, stadium_id, ?, 'SCHEDULED' FROM clubs WHERE id = 1", yesterday);
        fixtureId = jdbc.queryForObject("SELECT MAX(id) FROM fixtures WHERE season = '2099/00'", Integer.class);
        home = activePlayers(1);
        away = activePlayers(3);
        assertEquals(12, home.size());
        assertEquals(12, away.size());
    }

    /** 11 starters (90 min) + 1 substitute (20 min) per club, the score, goals and cards. */
    private MockHttpServletRequestBuilder sheet(MockHttpSession s, int hs, int as, List<Object[]> goals, List<Object[]> cards,
                                                String reason) {
        MockHttpServletRequestBuilder b = post("/admin/match-sheet/" + fixtureId).session(s).with(csrf())
                .param("homeScore", String.valueOf(hs)).param("awayScore", String.valueOf(as)).param("attendance", "9000");
        for (String side : List.of("home", "away")) {
            List<Integer> ids = side.equals("home") ? home : away;
            for (int i = 0; i < 12; i++) {
                b.param(side + "[" + i + "].playerId", String.valueOf(ids.get(i)))
                        .param(side + "[" + i + "].role", i < 11 ? "STARTER" : "SUB")
                        .param(side + "[" + i + "].minutes", i < 11 ? "90" : "20");
            }
        }
        for (int i = 0; i < goals.size(); i++) {
            Object[] g = goals.get(i);
            b.param("goals[" + i + "].minute", g[0].toString()).param("goals[" + i + "].scorerId", g[1].toString())
                    .param("goals[" + i + "].type", g[3].toString());
            if (g[2] != null) {
                b.param("goals[" + i + "].assistId", g[2].toString());
            }
        }
        for (int i = 0; i < cards.size(); i++) {
            Object[] c = cards.get(i);
            b.param("cards[" + i + "].minute", c[0].toString()).param("cards[" + i + "].playerId", c[1].toString())
                    .param("cards[" + i + "].type", c[2].toString());
        }
        if (reason != null) {
            b.param("editReason", reason);
        }
        return b;
    }

    private List<Object[]> goals() {
        return List.of(new Object[]{12, home.get(10), home.get(7), "NORMAL"},
                new Object[]{33, away.get(1), null, "OWN_GOAL"},          // counts for the home club
                new Object[]{61, away.get(10), away.get(8), "NORMAL"});
    }

    private List<Object[]> cards(boolean withRed) {
        List<Object[]> c = new java.util.ArrayList<>(List.of(new Object[]{20, home.get(3), "YELLOW"},
                new Object[]{55, home.get(3), "YELLOW"}));                // second yellow -> red
        if (withRed) {
            c.add(new Object[]{70, away.get(4), "RED"});
        }
        return c;
    }

    private String playerStatus(int playerId) {
        return jdbc.queryForObject("SELECT status FROM players WHERE id = ?", String.class, playerId);
    }

    @Test
    void resultWithOwnGoalSecondYellowAndRedThenEdit() throws Exception {
        MockHttpSession admin = login("admin");
        mvc.perform(get("/admin/match-sheet/" + fixtureId).session(admin)).andExpect(status().isOk());

        mvc.perform(sheet(admin, 2, 1, goals(), cards(true), null))
                .andExpect(status().is3xxRedirection()).andExpect(flash().attributeExists("successMessage"));
        flush();

        Map<String, Object> f = jdbc.queryForMap("SELECT status, home_score, away_score, result_entered_by FROM fixtures WHERE id = ?", fixtureId);
        assertEquals("PLAYED", f.get("status"));
        assertEquals(2, ((Number) f.get("home_score")).intValue());
        assertEquals(1, ((Number) f.get("away_score")).intValue());
        assertEquals(1, ((Number) f.get("result_entered_by")).intValue());
        assertEquals(1, jdbc.queryForObject("SELECT club_id FROM match_goals WHERE fixture_id = ? AND type = 'OWN_GOAL'",
                Integer.class, fixtureId), "the own goal counts for the home club");
        assertEquals(24, jdbc.queryForObject("SELECT COUNT(*) FROM player_match_stats WHERE fixture_id = ?", Integer.class, fixtureId));
        assertEquals("7.3", jdbc.queryForObject("SELECT calculated_rating FROM player_match_stats WHERE fixture_id = ? AND player_id = ?",
                String.class, fixtureId, home.get(10)), "goal + win bonus");
        assertEquals(1, jdbc.queryForObject("SELECT own_goals FROM player_match_stats WHERE fixture_id = ? AND player_id = ?",
                Integer.class, fixtureId, away.get(1)));
        // the second yellow is a RED card with a 1-match ban; both sent-off players are suspended
        assertEquals("Second yellow card", jdbc.queryForObject("SELECT reason FROM discipline_records WHERE fixture_id = ? "
                + "AND player_id = ? AND card_type = 'RED'", String.class, fixtureId, home.get(3)));
        assertEquals("SUSPENDED", playerStatus(home.get(3)));
        assertEquals("SUSPENDED", playerStatus(away.get(4)));
        // standings for the test season come from the score
        assertEquals(3, jdbc.queryForObject("SELECT points FROM v_standings WHERE season = '2099/00' AND club_id = 1", Integer.class));

        // an edit needs a reason
        mvc.perform(sheet(admin, 2, 1, goals(), cards(false), null))
                .andExpect(status().is3xxRedirection()).andExpect(flash().attributeExists("sheetErrors"));
        // a wrong score is refused with the error list
        MvcResult bad = mvc.perform(sheet(admin, 3, 1, goals(), cards(false), "Correcting the score"))
                .andExpect(flash().attributeExists("sheetErrors")).andReturn();
        assertTrue(bad.getFlashMap().get("sheetErrors").toString().contains("scored 3 but 2 goal(s)"));

        // the red card of the away player was a mistake: edit without it -> suspension recalculated, player ACTIVE again
        mvc.perform(sheet(admin, 2, 1, goals(), cards(false), "Red card was given to the wrong player"))
                .andExpect(status().is3xxRedirection()).andExpect(flash().attributeExists("successMessage"));
        flush();
        assertEquals("ACTIVE", playerStatus(away.get(4)));
        assertEquals("SUSPENDED", playerStatus(home.get(3)));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM discipline_records WHERE fixture_id = ? AND player_id = ?",
                Integer.class, fixtureId, away.get(4)));
        assertEquals("Red card was given to the wrong player",
                jdbc.queryForObject("SELECT result_edit_reason FROM fixtures WHERE id = ?", String.class, fixtureId));
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE table_name = 'fixtures' AND record_id = ? AND action = 'UPDATE'",
                Integer.class, fixtureId) >= 2);

        // rating adjustment
        int statId = jdbc.queryForObject("SELECT id FROM player_match_stats WHERE fixture_id = ? AND player_id = ?",
                Integer.class, fixtureId, home.get(10));
        mvc.perform(post("/admin/match-sheet/" + fixtureId + "/rating/" + statId).session(admin).with(csrf())
                .param("rating", "8.5").param("reason", "Man of the match by the panel")).andExpect(flash().attributeExists("successMessage"));
        mvc.perform(post("/admin/match-sheet/" + fixtureId + "/rating/" + statId).session(admin).with(csrf())
                .param("rating", "11").param("reason", "Too high")).andExpect(flash().attributeExists("errorMessage"));
        flush();
        assertEquals("8.5", jdbc.queryForObject("SELECT adjusted_rating FROM player_match_stats WHERE id = ?", String.class, statId));
    }

    @Test
    void suspendedPlayerCannotBeSelected() throws Exception {
        jdbc.update("UPDATE players SET status = 'SUSPENDED' WHERE id = ?", home.get(5));
        MockHttpSession admin = login("admin");
        MvcResult r = mvc.perform(sheet(admin, 2, 1, goals(), cards(false), null))
                .andExpect(flash().attributeExists("sheetErrors")).andReturn();
        assertTrue(r.getFlashMap().get("sheetErrors").toString().contains("is SUSPENDED"));
        assertEquals("SCHEDULED", jdbc.queryForObject("SELECT status FROM fixtures WHERE id = ?", String.class, fixtureId));
    }

    @Test
    void manualBanAndReduction() throws Exception {
        MockHttpSession admin = login("admin");
        mvc.perform(sheet(admin, 2, 1, goals(), cards(false), null)).andExpect(flash().attributeExists("successMessage"));
        int player = home.get(6);
        mvc.perform(post("/admin/discipline/ban").session(admin).with(csrf()).param("playerId", String.valueOf(player))
                .param("matches", "2").param("reason", "Violent conduct (committee)")).andExpect(flash().attributeExists("successMessage"));
        flush();
        assertEquals("SUSPENDED", playerStatus(player));
        mvc.perform(post("/admin/discipline/reduce").session(admin).with(csrf()).param("playerId", String.valueOf(player))
                .param("matches", "2").param("reason", "Appeal accepted")).andExpect(flash().attributeExists("successMessage"));
        flush();
        assertEquals("ACTIVE", playerStatus(player));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM discipline_records WHERE player_id = ? AND is_manual",
                Integer.class, player));
        mvc.perform(get("/admin/discipline").session(admin)).andExpect(status().isOk());
    }

    @Test
    void fundingMismatchAlertAndReview() throws Exception {
        MockHttpSession gov = login("gov");
        java.math.BigDecimal before = jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM government_funding WHERE club_id = 5",
                java.math.BigDecimal.class);
        mvc.perform(post("/government/funding").session(gov).with(csrf()).param("clubId", "5").param("amount", "18000000")
                        .param("date", "2026-12-01").param("budgetYear", "2026/27").param("purpose", "Season grant"))
                .andExpect(flash().attributeExists("successMessage"));
        int fundingId = jdbc.queryForObject("SELECT MAX(id) FROM government_funding WHERE club_id = 5", Integer.class);
        // correction: never more than what is left
        mvc.perform(post("/government/funding/correction").session(gov).with(csrf()).param("fundingId", String.valueOf(fundingId))
                .param("amount", "-19000000").param("note", "Too much")).andExpect(flash().attributeExists("errorMessage"));
        mvc.perform(post("/government/funding/correction").session(gov).with(csrf()).param("fundingId", String.valueOf(fundingId))
                .param("amount", "-3000000").param("note", "Grant is 15M")).andExpect(flash().attributeExists("successMessage"));
        flush();
        assertEquals(0, before.add(new java.math.BigDecimal("15000000")).compareTo(jdbc.queryForObject(
                "SELECT SUM(amount) FROM government_funding WHERE club_id = 5", java.math.BigDecimal.class)), "18M - 3M correction");

        mvc.perform(get("/government/funding").session(gov)).andExpect(status().isOk()).andExpect(content().string(containsString("Mismatch")));
        String page = mvc.perform(get("/government/reports").session(gov)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("FUNDING_MISMATCH:club5:[0-9.]+:[0-9.]+").matcher(page);
        assertTrue(m.find(), "the funding mismatch alert of club 5 is shown");
        String key = m.group();
        mvc.perform(post("/government/reports/review").session(gov).with(csrf()).param("alertKey", key)
                .param("note", "Club asked to record the grant")).andExpect(flash().attributeExists("successMessage"));
        mvc.perform(post("/government/reports/review").session(gov).with(csrf()).param("alertKey", key)
                .param("note", "Twice")).andExpect(flash().attributeExists("errorMessage"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM alert_reviews WHERE alert_key = ?", Integer.class, key));
        mvc.perform(get("/government/reports/export.pdf").session(gov)).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Content-Type", "application/pdf"));
        mvc.perform(get("/government/dashboard").session(gov)).andExpect(status().isOk());
        mvc.perform(get("/government/club-finance/5").session(gov)).andExpect(status().isOk());
        mvc.perform(get("/government/audit-log").session(gov)).andExpect(status().isOk());
    }

    @Test
    void rolesAreSeparated() throws Exception {
        MockHttpSession gov = login("gov");
        mvc.perform(get("/admin/clubs").session(gov)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/match-sheet/" + fixtureId).session(gov)).andExpect(status().isForbidden());
        MockHttpSession admin = login("admin");
        mvc.perform(get("/government/funding").session(admin)).andExpect(status().isForbidden());
        MockHttpSession director = login("director1");
        mvc.perform(get("/government/reports").session(director)).andExpect(status().isForbidden());
    }

    @Test
    void clubNameIsUniqueAndLicenceWarnsButSaves() throws Exception {
        MockHttpSession admin = login("admin");
        mvc.perform(post("/admin/clubs").session(admin).with(csrf()).param("name", "saint george").param("city", "Addis Ababa"))
                .andExpect(flash().attributeExists("errorMessage"));
        mvc.perform(post("/admin/clubs/5/licence").session(admin).with(csrf()).param("status", "LICENSED").param("note", "Reviewed by the committee"))
                .andExpect(flash().attributeExists("successMessage")).andExpect(flash().attributeExists("warningMessage"));
        flush();
        assertEquals("LICENSED", jdbc.queryForObject("SELECT licence_status FROM clubs WHERE id = 5", String.class));
    }
}
