package et.epl;

import et.epl.entity.Player;
import et.epl.entity.enums.ContractStatus;
import et.epl.entity.enums.PlayerStatus;
import et.epl.repository.ContractRepository;
import et.epl.repository.PlayerRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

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

/** Player registration (director) -> approval (admin) -> contract (director) -> the player's contract page. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PlayerRegistrationFlowTest {

    @Autowired MockMvc mvc;
    @Autowired PlayerRepository playerRepository;
    @Autowired ContractRepository contractRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

    private MockHttpSession login(String user) throws Exception {
        return (MockHttpSession) mvc.perform(formLogin("/login").user(user).password("1234")).andReturn()
                .getRequest().getSession(false);
    }

    private void sync() {
        em.flush();
        em.clear();
    }

    private int freeShirt(int clubId) {
        for (int n = 99; n > 0; n--) {
            Integer used = jdbc.queryForObject("SELECT COUNT(*) FROM players WHERE club_id = ? AND shirt_number = ? "
                    + "AND status NOT IN ('REJECTED','RELEASED')", Integer.class, clubId, n);
            if (used == 0) {
                return n;
            }
        }
        throw new IllegalStateException("no free shirt number");
    }

    private MockHttpServletRequestBuilder registration(MockHttpSession s, String nationalId, LocalDate dob, int shirt) {
        return post("/director/contracts/register").session(s).with(csrf())
                .param("firstName", "Dawit").param("lastName", "Test").param("dateOfBirth", dob.toString())
                .param("nationalId", nationalId).param("nationality", "Ethiopian").param("position", "MID")
                .param("shirtNumber", String.valueOf(shirt)).param("preferredFoot", "RIGHT");
    }

    private Player registered(String nationalId) {
        return playerRepository.findAll().stream().filter(p -> nationalId.equals(p.getNationalId())).findFirst().orElseThrow();
    }

    @Test
    void registerApproveContractAndPlayerPage() throws Exception {
        MockHttpSession director = login("director1");
        int shirt = freeShirt(1);
        mvc.perform(registration(director, "REG-12B-0001", LocalDate.of(2004, 5, 10), shirt))
                .andExpect(status().is3xxRedirection()).andExpect(flash().attributeExists("successMessage"));
        sync();
        Player p = registered("REG-12B-0001");
        assertEquals(PlayerStatus.PENDING, p.getStatus());
        assertEquals(1, p.getClub().getId());

        // a pending player cannot get a contract yet
        mvc.perform(post("/director/contracts/new").session(director).with(csrf()).param("playerId", p.getId().toString())
                        .param("startDate", "2026-12-01").param("endDate", "2028-06-30").param("monthlyWage", "40000"))
                .andExpect(flash().attributeExists("errorMessage"));

        MockHttpSession admin = login("admin");
        mvc.perform(get("/admin/player-approvals").session(admin)).andExpect(status().isOk())
                .andExpect(content().string(containsString("registration-" + p.getId())));
        mvc.perform(post("/admin/player-approvals/" + p.getId() + "/approve").session(admin).with(csrf()))
                .andExpect(flash().attributeExists("successMessage"));
        sync();
        assertEquals(PlayerStatus.ACTIVE, playerRepository.findById(p.getId()).orElseThrow().getStatus());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM player_club_history WHERE player_id = ? AND club_id = 1 "
                + "AND to_date IS NULL", Integer.class, p.getId()));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE table_name = 'players' AND record_id = ? "
                + "AND action = 'APPROVE'", Integer.class, p.getId()));

        // the director gives him a contract; a second one is refused
        mvc.perform(post("/director/contracts/new").session(director).with(csrf()).param("playerId", p.getId().toString())
                        .param("startDate", "2026-12-01").param("endDate", "2028-06-30").param("monthlyWage", "40000")
                        .param("signingBonus", "15000").param("releaseClause", "2000000"))
                .andExpect(status().is3xxRedirection()).andExpect(flash().attributeExists("successMessage"));
        sync();
        var contracts = contractRepository.findForPlayer(p.getId());
        assertEquals(1, contracts.size());
        assertEquals(ContractStatus.ACTIVE, contracts.get(0).getStatus());
        assertEquals(0, contracts.get(0).getSigningBonus().compareTo(new java.math.BigDecimal("15000")));
        mvc.perform(post("/director/contracts/new").session(director).with(csrf()).param("playerId", p.getId().toString())
                        .param("startDate", "2027-01-01").param("endDate", "2028-01-01").param("monthlyWage", "1000"))
                .andExpect(flash().attributeExists("errorMessage"));

        mvc.perform(get("/director/contracts").session(director).param("search", "Dawit")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Dawit Test")))
                .andExpect(content().string(containsString("ETB 40,000")));
        mvc.perform(get("/director/contracts/" + contracts.get(0).getId()).session(director)).andExpect(status().isOk())
                .andExpect(content().string(containsString("ETB 2,000,000")));
        // another club's director: 403
        mvc.perform(get("/director/contracts/" + contracts.get(0).getId()).session(login("director2"))).andExpect(status().isForbidden());
    }

    @Test
    void registrationRules() throws Exception {
        MockHttpSession director = login("director1");
        int shirt = freeShirt(1);
        // too young
        mvc.perform(registration(director, "REG-12B-0002", LocalDate.now().minusYears(15), shirt))
                .andExpect(flash().attributeExists("errorMessage"));
        // national id already used
        String usedId = jdbc.queryForObject("SELECT national_id FROM players ORDER BY id LIMIT 1", String.class);
        mvc.perform(registration(director, usedId, LocalDate.of(2000, 1, 1), shirt)).andExpect(flash().attributeExists("errorMessage"));
        // shirt number taken at the club
        Integer taken = jdbc.queryForObject("SELECT shirt_number FROM players WHERE club_id = 1 AND status = 'ACTIVE' "
                + "AND shirt_number IS NOT NULL LIMIT 1", Integer.class);
        mvc.perform(registration(director, "REG-12B-0003", LocalDate.of(2000, 1, 1), taken)).andExpect(flash().attributeExists("errorMessage"));
        // invalid form: no first name, shirt 120
        mvc.perform(post("/director/contracts/register").session(director).with(csrf()).param("lastName", "X")
                .param("dateOfBirth", "2000-01-01").param("nationalId", "REG-12B-0004").param("position", "GK")
                .param("shirtNumber", "120")).andExpect(flash().attributeExists("org.springframework.validation.BindingResult.registrationForm"));
        sync();
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM players WHERE national_id LIKE 'REG-12B-%'", Integer.class));
    }

    @Test
    void rejectNeedsAReasonAndIsAudited() throws Exception {
        mvc.perform(registration(login("director1"), "REG-12B-0005", LocalDate.of(2001, 3, 3), freeShirt(1)))
                .andExpect(flash().attributeExists("successMessage"));
        sync();
        Player p = registered("REG-12B-0005");
        MockHttpSession admin = login("admin");
        mvc.perform(post("/admin/player-approvals/" + p.getId() + "/reject").session(admin).with(csrf()).param("reason", ""))
                .andExpect(flash().attributeExists("errorMessage"));
        mvc.perform(post("/admin/player-approvals/" + p.getId() + "/reject").session(admin).with(csrf())
                .param("reason", "National ID card is not readable")).andExpect(flash().attributeExists("successMessage"));
        sync();
        assertEquals(PlayerStatus.REJECTED, playerRepository.findById(p.getId()).orElseThrow().getStatus());
        assertTrue(jdbc.queryForObject("SELECT new_value FROM audit_log WHERE table_name = 'players' AND record_id = ? "
                + "AND action = 'REJECT'", String.class, p.getId()).contains("not readable"));
        // a decided registration cannot be approved afterwards
        mvc.perform(post("/admin/player-approvals/" + p.getId() + "/approve").session(admin).with(csrf()))
                .andExpect(flash().attributeExists("errorMessage"));
    }

    @Test
    void accessRules() throws Exception {
        mvc.perform(get("/admin/player-approvals").session(login("director1"))).andExpect(status().isForbidden());
        mvc.perform(get("/director/contracts").session(login("manager1"))).andExpect(status().isForbidden());
        mvc.perform(get("/player/contract").session(login("director1"))).andExpect(status().isForbidden());
        mvc.perform(get("/player/contract").session(login("player1"))).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"playerInfo\"")));
        // a director cannot give a contract to another club's player
        Integer other = jdbc.queryForObject("SELECT MIN(id) FROM players WHERE club_id = 2", Integer.class);
        mvc.perform(post("/director/contracts/new").session(login("director1")).with(csrf()).param("playerId", other.toString())
                .param("startDate", "2026-12-01").param("endDate", "2027-12-01").param("monthlyWage", "1000"))
                .andExpect(status().isForbidden());
    }
}
