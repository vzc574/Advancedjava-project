package et.epl;

import et.epl.dto.MatchReportForm;
import et.epl.dto.RefereeAssignmentForm;
import et.epl.entity.enums.AssignmentRole;
import et.epl.entity.enums.CardType;
import et.epl.entity.enums.IntegrityStatus;
import et.epl.entity.enums.Role;
import et.epl.repository.RefereeQueries;
import et.epl.security.UserPrincipal;
import et.epl.service.AlertService;
import et.epl.service.BusinessRuleException;
import et.epl.service.integrity.IntegrityService;
import et.epl.service.referee.MatchReportService;
import et.epl.service.referee.RefereeAssignmentService;
import et.epl.service.referee.RefereeAssignmentService.Candidate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Stage 16A on the real MySQL: eligibility of referees (conflict, home city, double booking, rest days, grade, rotation),
 * the suggestion, secrecy of the assignments, the match report rules and the comparison with the match sheet,
 * integrity reports (anonymous, encrypted contact, private evidence, government counts only).
 * Own referees and fixtures (season 2031/32 for the eligibility, far-apart dates), so other tests are not touched.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class Stage16aRefereeTest {

    /** BCrypt of "1234" (as the demo users). */
    private static final String HASH = "$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6";
    private static final String SEASON = "2031/32";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired JdbcTemplate jdbc;
    @Autowired RefereeAssignmentService assignments;
    @Autowired MatchReportService reports;
    @Autowired IntegrityService integrity;
    @Autowired AlertService alertService;
    @Autowired MockMvc mvc;
    @Autowired Clock clock;

    private UserPrincipal admin;

    @BeforeAll
    void setUp() {
        Integer adminId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'admin'", Integer.class);
        admin = new UserPrincipal(adminId, "admin", "x", "Admin", Role.ADMIN, null, null, null, true, true);
    }

    // ===================================================================== helpers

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

    private record Ref(int id, int userId, String username) {
        UserPrincipal principal() {
            return new UserPrincipal(userId, username, "x", "Referee " + username, Role.REFEREE, null, null, null, true, true);
        }
    }

    private Ref referee(String grade, String city) {
        String username = "t16ref" + SEQ.incrementAndGet();
        int userId = insert("INSERT INTO users (username, password_hash, full_name, role) VALUES (?, ?, ?, 'REFEREE')",
                username, HASH, "Test Referee " + username);
        int id = insert("INSERT INTO referees (user_id, licence_no, grade, home_city, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                userId, "T16-" + username, grade, city);
        return new Ref(id, userId, username);
    }

    private int fixture(String season, int home, int away, LocalDateTime when, String status) {
        return insert("INSERT INTO fixtures (season, week, home_club_id, away_club_id, stadium_id, match_date, status) "
                + "VALUES (?, 93, ?, ?, 1, ?, ?)", season, home, away, when, status);
    }

    private void assign(int fixtureId, Ref r, String role) {
        insert("INSERT INTO referee_assignments (fixture_id, referee_id, role, status, fee, assigned_by, assigned_at) "
                + "VALUES (?, ?, ?, 'ASSIGNED', 1000, ?, ?)", fixtureId, r.id(), role, admin.getId(), LocalDateTime.now(clock));
    }

    private Candidate candidate(List<Candidate> list, Ref r) {
        return list.stream().filter(c -> c.referee().getId() == r.id()).findFirst().orElseThrow();
    }

    private MockHttpSession login(String username) throws Exception {
        return (MockHttpSession) mvc.perform(formLogin("/login").user(username).password("1234"))
                .andReturn().getRequest().getSession(false);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).withNano(0);
    }

    // ===================================================================== eligibility

    @Test
    void eligibilityRulesAndSuggestion() {
        LocalDateTime day = now().plusDays(400).withHour(16).withMinute(0).withSecond(0);
        int fx = fixture(SEASON, 4, 5, day, "SCHEDULED");                   // Fasil Kenema (Gondar) - Hawassa City (Hawassa)

        Ref ok = referee("FIFA", "Adama");
        Ref conflict = referee("FIFA", "Adama");
        jdbc.update("INSERT INTO referee_conflicts (referee_id, club_id, reason, declared_by, declared_at) VALUES (?, 5, 'Brother plays there', ?, NOW())",
                conflict.id(), admin.getId());
        Ref homeCity = referee("FIFA", "Hawassa");
        Ref doubleBooked = referee("FIFA", "Adama");
        assign(fixture(SEASON, 1, 2, day.withHour(19), "SCHEDULED"), doubleBooked, "ASSISTANT_1");
        Ref tired = referee("FIFA", "Adama");
        assign(fixture(SEASON, 1, 3, day.minusDays(2), "SCHEDULED"), tired, "MAIN");
        Ref rested = referee("FIFA", "Adama");
        assign(fixture(SEASON, 1, 3, day.minusDays(4), "SCHEDULED"), rested, "MAIN");    // 3 full rest days: fine
        Ref regional = referee("REGIONAL", "Adama");
        Ref rotation = referee("NATIONAL_A", "Adama");
        assign(fixture(SEASON, 4, 1, day.minusDays(30), "SCHEDULED"), rotation, "MAIN");
        assign(fixture(SEASON, 2, 4, day.minusDays(60), "SCHEDULED"), rotation, "MAIN");   // twice with club 4 already
        Ref suspended = referee("FIFA", "Adama");
        jdbc.update("UPDATE referees SET status = 'SUSPENDED' WHERE id = ?", suspended.id());

        assertTrue(assignments.isBigMatch(fx), "no table yet in 2031/32: every club is in the top 6");
        List<Candidate> all = assignments.candidates(fx);
        assertTrue(candidate(all, ok).eligibleFor(AssignmentRole.MAIN));
        assertTrue(candidate(all, rested).eligibleFor(AssignmentRole.MAIN), "3 rest days are enough");
        for (Ref r : List.of(conflict, homeCity, doubleBooked, tired, suspended)) {
            Candidate c = candidate(all, r);
            assertFalse(c.eligibleFor(AssignmentRole.MAIN), r.username());
            assertFalse(c.eligibleFor(AssignmentRole.ASSISTANT_1), r.username());
            assertEquals(1, c.otherReasons().size(), r.username() + " " + c.otherReasons());
        }
        assertTrue(candidate(all, conflict).otherReasons().get(0).contains("Hawassa City"));
        assertTrue(candidate(all, homeCity).otherReasons().get(0).contains("Hawassa"));
        // grade and rotation only for the MAIN referee
        assertFalse(candidate(all, regional).eligibleFor(AssignmentRole.MAIN));
        assertTrue(candidate(all, regional).eligibleFor(AssignmentRole.FOURTH));
        assertFalse(candidate(all, rotation).eligibleFor(AssignmentRole.MAIN));
        assertTrue(candidate(all, rotation).mainReasons().get(0).contains("Fasil Kenema"));
        assertTrue(candidate(all, rotation).eligibleFor(AssignmentRole.ASSISTANT_2));

        // the suggestion never returns an ineligible referee
        for (int i = 0; i < 25; i++) {
            Map<AssignmentRole, Integer> s = assignments.suggest(fx);
            assertEquals(4, s.values().stream().distinct().count(), "four different officials");
            for (var e : s.entrySet()) {
                assertNotNull(e.getValue());
                Candidate c = all.stream().filter(x -> x.referee().getId().equals(e.getValue())).findFirst().orElseThrow();
                assertTrue(c.eligibleFor(e.getKey()), e.getKey() + " " + c.referee().getLicenceNo());
            }
        }

        // saving: an ineligible MAIN is refused; then the suggestion is saved, a change makes the old row REPLACED
        RefereeAssignmentForm form = new RefereeAssignmentForm();
        form.setMain(regional.id());
        form.setAssistant1(ok.id());
        form.setAssistant2(rested.id());
        form.setFourth(rotation.id());
        assertThrows(BusinessRuleException.class, () -> assignments.assign(admin, fx, form, "127.0.0.1"));
        form.setMain(ok.id());
        form.setFourth(regional.id());
        form.setAssistant2(rotation.id());
        form.setAssistant1(rested.id());
        assertEquals(4, assignments.assign(admin, fx, form, "127.0.0.1").changed());
        form.setFourth(homeCity.id());
        assertThrows(BusinessRuleException.class, () -> assignments.assign(admin, fx, form, "127.0.0.1"), "home city");
        Ref other = referee("NATIONAL_B", "Jimma");
        form.setFourth(other.id());
        assertEquals(1, assignments.assign(admin, fx, form, "127.0.0.1").changed());
        assertEquals("REPLACED", jdbc.queryForObject("SELECT status FROM referee_assignments WHERE fixture_id = ? AND referee_id = ?",
                String.class, fx, regional.id()));
        assertEquals(new BigDecimal("2000.00"), jdbc.queryForObject("SELECT fee FROM referee_assignments WHERE fixture_id = ? "
                + "AND referee_id = ?", BigDecimal.class, fx, other.id()), "fee of NATIONAL_B fourth official");
        // the referee now officiates fx: another match the same day is excluded for him
        assertFalse(assignments.candidates(fixture(SEASON, 1, 3, day.withHour(10), "SCHEDULED")).stream()
                .filter(c -> c.referee().getId() == ok.id()).findFirst().orElseThrow().eligibleFor(AssignmentRole.MAIN));
    }

    // ===================================================================== secrecy

    @Test
    void assignmentsAreSecretUntilThePublicationTime() throws Exception {
        Ref r = referee("FIFA", "Dessie");
        LocalDateTime soon = now().plusHours(10);                 // within 24 h: public
        LocalDateTime later = now().plusDays(3);                  // secret
        int secret = fixture("2026/27", 1, 2, later, "SCHEDULED");
        int open = fixture("2026/27", 2, 1, soon, "SCHEDULED");
        Ref r2 = referee("FIFA", "Dessie");
        assign(secret, r, "MAIN");
        assign(open, r2, "MAIN");
        String secretName = "Test Referee " + r.username();
        String openName = "Test Referee " + r2.username();

        Map<Integer, List<RefereeAssignmentService.Official>> pub = assignments.publicOfficials(List.of(secret, open));
        assertFalse(pub.containsKey(secret));
        assertEquals(openName, pub.get(open).get(0).name());
        var club = assignments.clubMatches(1);
        assertTrue(club.stream().anyMatch(m -> m.fixture().getId() == secret && !m.published() && m.officials().isEmpty()));
        assertTrue(club.stream().anyMatch(m -> m.fixture().getId() == open && m.published() && m.officials().size() == 1));

        MockHttpSession director = login("director1");
        String page = mvc.perform(get("/director/officials").session(director)).andReturn().getResponse().getContentAsString();
        assertFalse(page.contains(secretName), "director sees a secret assignment");
        assertTrue(page.contains(openName), "director must see the published assignment");
        String fixtures = mvc.perform(get("/fixtures").param("season", "2026/27").param("week", "93"))
                .andReturn().getResponse().getContentAsString();
        assertFalse(fixtures.contains(secretName), "public page shows a secret assignment");
        assertTrue(fixtures.contains(openName), "public page must show the published assignment");
        // the assigned referee and the admin see it
        String portal = mvc.perform(get("/referee/dashboard").session(login(r.username()))).andReturn().getResponse().getContentAsString();
        assertTrue(portal.contains("Saint George - Ethiopian Coffee"));
        String adminPage = mvc.perform(get("/admin/referee-assignments/" + secret).session(login("admin"))).andReturn().getResponse()
                .getContentAsString();
        assertTrue(adminPage.contains(secretName));
    }

    // ===================================================================== match report

    @Test
    void onlyTheMainRefereeReportsWithin48Hours() {
        Ref main = referee("FIFA", "Dessie");
        Ref assistant = referee("NATIONAL_B", "Dessie");
        int fx = fixture("2032/33", 4, 5, now().minusHours(2), "SCHEDULED");
        assign(fx, main, "MAIN");
        assign(fx, assistant, "ASSISTANT_1");
        int late = fixture("2032/33", 4, 5, now().minusHours(50), "SCHEDULED");
        assign(late, main, "MAIN");
        int future = fixture("2032/33", 4, 5, now().plusDays(2), "SCHEDULED");
        assign(future, main, "MAIN");

        int homePlayer = jdbc.queryForObject("SELECT MIN(id) FROM players WHERE club_id = 4 AND status = 'ACTIVE'", Integer.class);
        int awayPlayer = jdbc.queryForObject("SELECT MIN(id) FROM players WHERE club_id = 5 AND status = 'ACTIVE'", Integer.class);
        int outsider = jdbc.queryForObject("SELECT MIN(id) FROM players WHERE club_id = 1 AND status = 'ACTIVE'", Integer.class);

        MatchReportForm form = new MatchReportForm();
        form.setHomeScore(2);
        form.setAwayScore(1);
        form.setIncidents("Coach of the away team sent to the stands in minute 70.");
        form.getCards().add(card(homePlayer, 30, CardType.YELLOW));
        form.getCards().add(card(awayPlayer, 55, CardType.RED));

        assertThrows(BusinessRuleException.class, () -> reports.submit(assistant.principal(), fx, form, "1"), "assistant");
        assertThrows(BusinessRuleException.class, () -> reports.submit(main.principal(), late, form, "1"), "after 48 hours");
        assertThrows(BusinessRuleException.class, () -> reports.submit(main.principal(), future, form, "1"), "before kick-off");
        MatchReportForm wrong = new MatchReportForm();
        wrong.setHomeScore(0);
        wrong.setAwayScore(0);
        wrong.getCards().add(card(outsider, 10, CardType.YELLOW));
        assertThrows(BusinessRuleException.class, () -> reports.submit(main.principal(), fx, wrong, "1"), "player of another club");

        reports.submit(main.principal(), fx, form, "1");
        assertThrows(BusinessRuleException.class, () -> reports.submit(main.principal(), fx, form, "1"), "only once");

        // the admin enters a different result: 1-1, the home player's yellow but no red card
        jdbc.update("UPDATE fixtures SET status = 'PLAYED', home_score = 1, away_score = 1 WHERE id = ?", fx);
        jdbc.update("INSERT INTO discipline_records (player_id, fixture_id, card_type, minute) VALUES (?, ?, 'YELLOW', 30)", homePlayer, fx);
        var cmp = reports.forSheet(fx).orElseThrow();
        assertTrue(cmp.sheetSaved());
        assertEquals(List.of("SCORE", "CARDS"), cmp.differences().stream().map(MatchReportService.Difference::kind).toList());
        assertEquals("0Y 1R", cmp.differences().get(1).report());
        assertTrue(alertService.current().stream().anyMatch(a -> a.key().equals("REFEREE_REPORT_MISMATCH:fx" + fx)));

        reports.verify(admin, fx, "1");
        assertEquals("VERIFIED", jdbc.queryForObject("SELECT status FROM match_reports WHERE fixture_id = ?", String.class, fx));
    }

    private static MatchReportForm.CardRow card(int playerId, int minute, CardType type) {
        MatchReportForm.CardRow c = new MatchReportForm.CardRow();
        c.setPlayerId(playerId);
        c.setMinute(minute);
        c.setType(type);
        return c;
    }

    @Test
    void secondYellowOnTheSheetEqualsTwoYellowsInTheReport() {
        var a = new RefereeQueries.Card(1, "A", "YELLOW");
        assertTrue(MatchReportService.differences(1, 0, 1, 0, List.of(a, a), List.of(a, a)).isEmpty());
        assertEquals(1, MatchReportService.differences(1, 0, 1, 0, List.of(a), List.of(a, a)).size());
    }

    // ===================================================================== integrity

    @Test
    void anonymousIntegrityReportIsEncryptedPrivateAndCountedOnly() throws Exception {
        BufferedImage img = new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(img, "png", png);
        String contact = "whistle 0911 223344";
        String description = "The goalkeeper was offered money before the match by a man from a betting group.";

        MvcResult r = mvc.perform(multipart("/integrity/report")
                        .file(new MockMultipartFile("evidence", "photo.png", "image/png", png.toByteArray()))
                        .param("category", "BRIBERY").param("description", description).param("contact", contact)
                        .with(csrf()))
                .andReturn();
        assertEquals("/integrity/submitted", r.getResponse().getRedirectedUrl());
        String code = (String) r.getFlashMap().get("trackingCode");
        assertNotNull(code);
        assertTrue(code.matches("IR-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}"), code);

        Map<String, Object> row = jdbc.queryForMap("SELECT id, reporter_user_id, reporter_contact_encrypted, evidence_path, status "
                + "FROM integrity_reports WHERE tracking_code = ?", code);
        int id = ((Number) row.get("id")).intValue();
        String raw = (String) row.get("reporter_contact_encrypted");
        assertNull(row.get("reporter_user_id"));
        assertTrue(raw.startsWith("v1:"), raw);
        assertFalse(raw.contains("0911"), "contact must not be stored as plain text");
        assertTrue(((String) row.get("evidence_path")).startsWith("evidence/"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE table_name = 'integrity_reports' AND record_id = ? "
                + "AND (user_id IS NOT NULL OR ip_address IS NOT NULL OR new_value LIKE '%0911%')", Integer.class, id));

        // status by code only (also typed in lower case without dashes)
        assertEquals(IntegrityStatus.RECEIVED, integrity.status(code.toLowerCase().replace("-", " ")).orElseThrow());
        MvcResult s = mvc.perform(post("/integrity/status").param("code", code).with(csrf())).andReturn();
        assertEquals(IntegrityStatus.RECEIVED, s.getFlashMap().get("reportStatus"));

        // the evidence: only ADMIN; never under the public /uploads
        String evidence = "/admin/integrity/" + id + "/evidence";
        assertEquals(302, mvc.perform(get(evidence)).andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get(evidence).session(login("gov"))).andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get(evidence).session(login("director1"))).andReturn().getResponse().getStatus());
        String file = ((String) row.get("evidence_path")).substring("evidence/".length());
        assertEquals(404, mvc.perform(get("/uploads/evidence/" + file)).andReturn().getResponse().getStatus());
        MockHttpSession adminSession = login("admin");
        var download = mvc.perform(get(evidence).session(adminSession)).andReturn().getResponse();
        assertEquals(200, download.getStatus());
        assertEquals("image/png", download.getContentType());

        // the admin sees the decrypted contact; every view is audited
        String detail = mvc.perform(get("/admin/integrity/" + id).session(adminSession)).andReturn().getResponse().getContentAsString();
        assertTrue(detail.contains(contact));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE table_name = 'integrity_reports' AND record_id = ? "
                + "AND action = 'VIEW'", Integer.class, id));

        // the government sees counts only
        MockHttpSession gov = login("gov");
        assertEquals(403, mvc.perform(get("/admin/integrity/" + id).session(gov)).andReturn().getResponse().getStatus());
        String counts = mvc.perform(get("/government/integrity").session(gov)).andReturn().getResponse().getContentAsString();
        assertTrue(counts.contains("integrityCounts"));
        assertFalse(counts.contains("goalkeeper"));
        assertFalse(counts.contains("0911"));
        assertTrue(integrity.counts().get(et.epl.entity.enums.IntegrityCategory.BRIBERY).get(IntegrityStatus.RECEIVED) >= 1);

        // closing needs an outcome
        assertThrows(BusinessRuleException.class, () -> integrity.update(admin, id, IntegrityStatus.CLOSED, null, "1"));
        integrity.update(admin, id, IntegrityStatus.INVESTIGATING, "Passed to the federation", "1");
        assertEquals("INVESTIGATING", jdbc.queryForObject("SELECT status FROM integrity_reports WHERE id = ?", String.class, id));
    }

    @Test
    void refereeAccountsAreCreatedOnlyOnTheRefereesPage() throws Exception {
        MockHttpSession adminSession = login("admin");
        var res = mvc.perform(post("/admin/referees").session(adminSession).with(csrf())
                .param("fullName", "New Referee").param("username", "t16newref").param("licenceNo", "eth-ref-900")
                .param("grade", "NATIONAL_B").param("homeCity", "Adama")).andReturn();
        assertEquals("/admin/referees", res.getResponse().getRedirectedUrl());
        assertNotNull(res.getFlashMap().get("tempPassword"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM users u JOIN referees r ON r.user_id = u.id "
                + "WHERE u.username = 't16newref' AND u.role = 'REFEREE' AND u.must_change_password AND r.licence_no = 'ETH-REF-900'", Integer.class));
        assertEquals(200, mvc.perform(get("/admin/referees").session(adminSession)).andReturn().getResponse().getStatus());
    }
}
