package et.epl;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Stage 13: public player pages, privacy, statistics, trophies, awards, club-side profile editing. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Stage13FlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;

    /** The test is one transaction: write JPA changes before reading them with JDBC. */
    private void flush() {
        em.flush();
        em.clear();
    }

    private MockHttpSession login(String user) throws Exception {
        return (MockHttpSession) mvc.perform(formLogin("/login").user(user).password("1234")).andReturn()
                .getRequest().getSession(false);
    }

    private int playerOf(String username) {
        return jdbc.queryForObject("SELECT player_id FROM users WHERE username = ?", Integer.class, username);
    }

    @Test
    void publicPagesWithoutLogin() throws Exception {
        int id = playerOf("player1");
        for (String url : new String[]{"/players", "/players/" + id, "/players/" + id + "?tab=matches",
                "/players/" + id + "?tab=career", "/players/" + id + "?tab=trophies", "/stats", "/stats?season=2025/26",
                "/trophies", "/players/compare", "/players/compare?a=" + id + "&b=" + (id + 1), "/club/1"}) {
            mvc.perform(get(url)).andExpect(status().isOk());
        }
        String name = jdbc.queryForObject("SELECT CONCAT(first_name, ' ', last_name) FROM players WHERE id = ?", String.class, id);
        mvc.perform(get("/players/" + id)).andExpect(content().string(containsString("<title>" + name + " - Saint George")))
                .andExpect(content().string(containsString("name=\"description\" content=\"" + name)));
        mvc.perform(get("/players/999999")).andExpect(status().isNotFound());
        // a PENDING registration has no public profile
        Integer pending = jdbc.queryForObject("SELECT MIN(id) FROM players WHERE status = 'PENDING'", Integer.class);
        mvc.perform(get("/players/" + pending)).andExpect(status().isNotFound());
    }

    @Test
    void adminPagesNeedTheAdminRole() throws Exception {
        for (String url : new String[]{"/admin/trophies", "/admin/awards"}) {
            mvc.perform(get(url)).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
            mvc.perform(get(url).session(login("director1"))).andExpect(status().isForbidden());
            mvc.perform(get(url).session(login("admin"))).andExpect(status().isOk());
        }
    }

    @Test
    void publicProfileHidesPrivateData() throws Exception {
        int id = playerOf("player1");
        jdbc.update("UPDATE players SET status = 'INJURED', injury_description = 'Hamstring tear, MRI on Friday' WHERE id = ?", id);
        Map<String, Object> p = jdbc.queryForMap("SELECT national_id, date_of_birth FROM players WHERE id = ?", id);
        BigDecimal wage = jdbc.queryForObject("SELECT MAX(monthly_wage) FROM contracts WHERE player_id = ?", BigDecimal.class, id);
        LocalDate dob = ((java.sql.Date) p.get("date_of_birth")).toLocalDate();
        String wageText = String.format("%,d", wage.longValue());
        for (String tab : new String[]{"overview", "matches", "career", "trophies"}) {
            String html = mvc.perform(get("/players/" + id).param("tab", tab)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertFalse(html.contains((String) p.get("national_id")), tab + ": national id shown");
            assertFalse(html.contains(dob.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))), tab + ": date of birth shown");
            assertFalse(html.contains(dob.toString()), tab + ": date of birth shown");
            assertFalse(html.contains(wageText), tab + ": wage shown");
            assertFalse(html.contains("Hamstring"), tab + ": injury description shown");
            assertTrue(html.contains("Unavailable"), tab + ": availability badge missing");
        }
        // the club page and the players list do not show it either
        mvc.perform(get("/club/1")).andExpect(content().string(not(containsString("Hamstring"))));
        mvc.perform(get("/players")).andExpect(content().string(not(containsString("Hamstring"))));
    }

    @Test
    void playersListFiltersAndSorts() throws Exception {
        String html = mvc.perform(get("/players").param("position", "GK").param("club", "1"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        Integer gk = jdbc.queryForObject("SELECT MIN(p.id) FROM players p WHERE club_id = 1 AND position = 'GK' "
                + "AND status IN ('ACTIVE','INJURED','SUSPENDED')", Integer.class);
        Integer fwd = jdbc.queryForObject("SELECT MIN(id) FROM players WHERE club_id = 1 AND position = 'FWD' "
                + "AND status IN ('ACTIVE','INJURED','SUSPENDED')", Integer.class);
        assertTrue(html.contains("id=\"pcard-" + gk + "\""));
        assertFalse(html.contains("id=\"pcard-" + fwd + "\""));
        // nobody reaches an overall of 9.9 in the demo data
        mvc.perform(get("/players").param("minOverall", "9.9")).andExpect(content().string(containsString("No players match")));
        // stats hub: the top scorer of 2025/26 is listed
        String top = jdbc.queryForObject("SELECT player_name FROM v_top_scorers WHERE season = '2025/26' ORDER BY position, goals DESC LIMIT 1",
                String.class);
        mvc.perform(get("/stats").param("season", "2025/26")).andExpect(content().string(containsString(top)));
    }

    @Test
    void awardGivenAndRemovedIsAudited() throws Exception {
        MockHttpSession admin = login("admin");
        int id = playerOf("player1");
        mvc.perform(post("/admin/awards").session(admin).with(csrf()).param("award", "PLAYER_OF_THE_SEASON")
                .param("playerId", String.valueOf(id)).param("season", "2025/26"))
                .andExpect(flash().attributeExists("successMessage"));
        flush();
        Integer awardId = jdbc.queryForObject("SELECT id FROM player_awards WHERE player_id = ? AND award = 'PLAYER_OF_THE_SEASON' "
                + "AND season = '2025/26'", Integer.class, id);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE table_name = 'player_awards' AND record_id = ? "
                + "AND action = 'CREATE'", Integer.class, awardId));
        // the same award again: refused; POTM without a month: refused
        mvc.perform(post("/admin/awards").session(admin).with(csrf()).param("award", "PLAYER_OF_THE_SEASON")
                .param("playerId", String.valueOf(id)).param("season", "2025/26")).andExpect(flash().attributeExists("errorMessage"));
        mvc.perform(post("/admin/awards").session(admin).with(csrf()).param("award", "PLAYER_OF_THE_MONTH")
                .param("playerId", String.valueOf(id)).param("season", "2025/26")).andExpect(flash().attributeExists("errorMessage"));
        // public profile shows it
        mvc.perform(get("/players/" + id).param("tab", "trophies")).andExpect(content().string(containsString("Player of the season")));
        // removing needs a reason
        mvc.perform(post("/admin/awards/" + awardId + "/remove").session(admin).with(csrf()).param("reason", "x"))
                .andExpect(flash().attributeExists("errorMessage"));
        mvc.perform(post("/admin/awards/" + awardId + "/remove").session(admin).with(csrf()).param("reason", "Given by mistake"))
                .andExpect(flash().attributeExists("successMessage"));
        flush();
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM player_awards WHERE id = ?", Integer.class, awardId));
        assertTrue(jdbc.queryForObject("SELECT new_value FROM audit_log WHERE table_name = 'player_awards' AND record_id = ? "
                + "AND action = 'DELETE'", String.class, awardId).contains("Given by mistake"));
    }

    @Test
    void trophyOncePerSeasonAndChampionSuggestion() throws Exception {
        MockHttpSession admin = login("admin");
        Integer league = jdbc.queryForObject("SELECT id FROM trophies WHERE type = 'LEAGUE' LIMIT 1", Integer.class);
        // 2025/26 is complete in the demo data: the leader of the final table is suggested
        mvc.perform(get("/admin/trophies").session(admin).param("season", "2025/26"))
                .andExpect(content().string(containsString("id=\"confirmChampion\"")));
        // 2026/27 is not complete: no suggestion
        mvc.perform(get("/admin/trophies").session(admin).param("season", "2026/27"))
                .andExpect(content().string(not(containsString("id=\"confirmChampion\""))));
        mvc.perform(post("/admin/trophies/assign").session(admin).with(csrf()).param("trophyId", league.toString())
                .param("clubId", "3").param("season", "2025/26")).andExpect(flash().attributeExists("successMessage"));
        flush();
        mvc.perform(post("/admin/trophies/assign").session(admin).with(csrf()).param("trophyId", league.toString())
                .param("clubId", "4").param("season", "2025/26")).andExpect(flash().attributeExists("errorMessage"));
        Integer win = jdbc.queryForObject("SELECT id FROM club_trophies WHERE trophy_id = ? AND season = '2025/26'", Integer.class, league);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE table_name = 'club_trophies' AND record_id = ?",
                Integer.class, win));
        mvc.perform(get("/club/3")).andExpect(content().string(containsString("id=\"trophyCabinet\"")))
                .andExpect(content().string(containsString("2025/26")));
        mvc.perform(get("/trophies")).andExpect(content().string(containsString("2025/26")));
    }

    @Test
    void clubEditsOnlyItsOwnPlayers() throws Exception {
        MockHttpSession manager = login("manager1");
        Integer own = jdbc.queryForObject("SELECT MIN(id) FROM players WHERE club_id = 1 AND status = 'ACTIVE'", Integer.class);
        Integer other = jdbc.queryForObject("SELECT MIN(id) FROM players WHERE club_id = 2 AND status = 'ACTIVE'", Integer.class);
        mvc.perform(get("/manager/squad/" + own + "/profile").session(manager)).andExpect(status().isOk());
        mvc.perform(post("/manager/squad/" + own + "/profile").session(manager).with(csrf()).param("heightCm", "183")
                .param("weightKg", "76").param("preferredFoot", "LEFT").param("bio", "Captain since 2024.\nLoves free kicks."))
                .andExpect(flash().attributeExists("successMessage"));
        flush();
        assertEquals(183, jdbc.queryForObject("SELECT height_cm FROM players WHERE id = ?", Integer.class, own));
        assertTrue(jdbc.queryForObject("SELECT new_value FROM audit_log WHERE table_name = 'players' AND record_id = ? "
                + "ORDER BY id DESC LIMIT 1", String.class, own).contains("183"));
        mvc.perform(get("/players/" + own)).andExpect(content().string(containsString("Loves free kicks.")))
                .andExpect(content().string(containsString("183 cm")));
        // out of range: refused, nothing saved
        mvc.perform(post("/director/squad/" + own + "/profile").session(login("director1")).with(csrf()).param("heightCm", "250"))
                .andExpect(flash().attributeExists("org.springframework.validation.BindingResult.profileForm"));
        flush();
        assertEquals(183, jdbc.queryForObject("SELECT height_cm FROM players WHERE id = ?", Integer.class, own));
        // another club's player: 403
        mvc.perform(get("/manager/squad/" + other + "/profile").session(manager)).andExpect(status().isForbidden());
        mvc.perform(post("/director/squad/" + other + "/profile").session(login("director1")).with(csrf()).param("heightCm", "180"))
                .andExpect(status().isForbidden());
    }

    @Test
    void playerDashboardShowsTheRatingCard() throws Exception {
        int id = playerOf("player1");
        mvc.perform(get("/player/dashboard").session(login("player1"))).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"myRatingCard\"")))
                .andExpect(content().string(containsString("href=\"/players/" + id + "\"")));
    }
}
