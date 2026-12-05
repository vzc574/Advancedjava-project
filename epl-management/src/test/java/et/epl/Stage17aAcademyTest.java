package et.epl;

import et.epl.dto.AcademyEvaluationForm;
import et.epl.dto.AcademyPlayerEditForm;
import et.epl.dto.AcademyPlayerForm;
import et.epl.dto.AcademyPromoteForm;
import et.epl.dto.AcademySessionForm;
import et.epl.entity.AcademyPlayer;
import et.epl.entity.AcademySession;
import et.epl.entity.Player;
import et.epl.entity.enums.AcademySessionType;
import et.epl.entity.enums.AgeGroup;
import et.epl.entity.enums.Position;
import et.epl.entity.enums.Role;
import et.epl.repository.AcademyQueries;
import et.epl.security.UserPrincipal;
import et.epl.service.BusinessRuleException;
import et.epl.service.LicensingService;
import et.epl.service.TransferApprovalService;
import et.epl.service.academy.AcademyCrypto;
import et.epl.service.academy.AcademyService;
import et.epl.service.academy.TrainingCompensationService;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.IllegalTransactionStateException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Stage 17A on the real MySQL: age-group eligibility, birth certificate and consent rules, promotion, age-fraud detection,
 * the access rules for minors' data (other club 403, manager / player nothing, admin aggregates, government counts, no
 * youth data on public pages), encryption of guardian data, the academy access log, and training compensation inside the
 * transfer approval transaction. Clubs 4 (academy A) and 5 (academy B) with the demo U17 / U20 teams of the current season.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class Stage17aAcademyTest {

    private static final String HASH = "$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6";
    private static final int CLUB_A = 4;
    private static final int CLUB_B = 5;
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired JdbcTemplate jdbc;
    @Autowired AcademyService academy;
    @Autowired AcademyCrypto crypto;
    @Autowired AcademyQueries queries;
    @Autowired TrainingCompensationService compensation;
    @Autowired TransferApprovalService approvals;
    @Autowired LicensingService licensing;
    @Autowired MockMvc mvc;
    @Autowired Clock clock;

    private UserPrincipal staffA;
    private UserPrincipal staffB;
    private UserPrincipal directorA;
    private UserPrincipal managerA;
    private UserPrincipal playerUser;
    private UserPrincipal admin;
    private UserPrincipal gov;
    private String season;
    private int u17A;
    private int u20A;
    private int u17B;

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

    private UserPrincipal user(Role role, Integer clubId, Integer playerId) {
        String username = "t17a" + role.name().toLowerCase() + SEQ.incrementAndGet();
        int id = insert("INSERT INTO users (username, password_hash, full_name, role, club_id, player_id) VALUES (?, ?, ?, ?, ?, ?)",
                username, HASH, "Test " + username, role.name(), clubId, playerId);
        return new UserPrincipal(id, username, "x", "Test " + username, role, clubId, null, playerId, true, true);
    }

    private int team(int clubId, String ageGroup) {
        return jdbc.queryForObject("SELECT id FROM academy_teams WHERE club_id = ? AND age_group = ? AND season = ?", Integer.class,
                clubId, ageGroup, season);
    }

    private static byte[] png() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private AcademyPlayerForm form(int teamId, String first, String last, LocalDate dob, boolean consent) throws Exception {
        AcademyPlayerForm f = new AcademyPlayerForm();
        f.setTeamId(teamId);
        f.setFirstName(first);
        f.setLastName(last);
        f.setDateOfBirth(dob);
        f.setPosition(Position.MID);
        f.setJoinedDate(LocalDate.now(clock).minusMonths(3));
        f.setGuardianName("Guardian T17A-SECRET");
        f.setGuardianPhone("+251 911 000 111");
        f.setSchoolName("Test School");
        f.setConsentGiven(consent);
        f.setConsentDate(consent ? LocalDate.now(clock).minusMonths(3) : null);
        f.setBirthDocument(new MockMultipartFile("birthDocument", "birth.png", "image/png", png()));
        return f;
    }

    private AcademyPlayer register(UserPrincipal u, int teamId, LocalDate dob, boolean consent) throws Exception {
        int n = SEQ.incrementAndGet();
        return academy.register(u, form(teamId, "Youth" + n, "Tester" + n, dob, consent), "127.0.0.1").player();
    }

    /** Born so that the player is exactly `ageOnCutOff` on 1 January of the season year (and a bit older today). */
    private LocalDate bornForCutOff(int ageOnCutOff) {
        return AgeGroup.cutOff(season).minusYears(ageOnCutOff).minusMonths(5);
    }

    private MockHttpSession login(String username) throws Exception {
        return (MockHttpSession) mvc.perform(formLogin("/login").user(username).password("1234"))
                .andReturn().getRequest().getSession(false);
    }

    @BeforeAll
    void setUp() {
        season = jdbc.queryForObject("SELECT setting_value FROM system_settings WHERE setting_key = 'current_season'", String.class);
        staffA = user(Role.ACADEMY, CLUB_A, null);
        staffB = user(Role.ACADEMY, CLUB_B, null);
        directorA = user(Role.DIRECTOR, CLUB_A, null);
        managerA = user(Role.MANAGER, CLUB_A, null);
        int pro = jdbc.queryForObject("SELECT MIN(id) FROM players WHERE club_id = ? AND status = 'ACTIVE'", Integer.class, CLUB_A);
        playerUser = user(Role.PLAYER, CLUB_A, pro);
        admin = new UserPrincipal(1, "admin", "x", "Admin", Role.ADMIN, null, null, null, true, true);
        gov = new UserPrincipal(2, "gov", "x", "Gov", Role.GOVERNMENT, null, null, null, true, true);
        u17A = team(CLUB_A, "U17");
        u20A = team(CLUB_A, "U20");
        u17B = team(CLUB_B, "U17");
    }

    // ===================================================================== eligibility, birth certificate, consent

    @Test
    void ageGroupEligibilityFromTheCutOffDate() throws Exception {
        assertEquals(LocalDate.of(Integer.parseInt(season.substring(0, 4)), 1, 1), AgeGroup.cutOff(season));
        assertTrue(AgeGroup.U17.eligible(bornForCutOff(16), season));
        assertFalse(AgeGroup.U17.eligible(bornForCutOff(17), season));
        assertTrue(AgeGroup.U20.eligible(bornForCutOff(19), season));
        assertFalse(AgeGroup.U13.eligible(bornForCutOff(13), season));

        assertNotNull(register(staffA, u17A, bornForCutOff(16), true));
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> register(staffA, u17A, bornForCutOff(17), true));
        assertTrue(e.getMessage().contains("U17"), e.getMessage());

        // the birth certificate is required
        AcademyPlayerForm noDoc = form(u17A, "NoDoc", "Tester", bornForCutOff(15), true);
        noDoc.setBirthDocument(null);
        assertThrows(BusinessRuleException.class, () -> academy.register(staffA, noDoc, "127.0.0.1"));

        // another club's team: 403
        assertThrows(AccessDeniedException.class, () -> register(staffA, u17B, bornForCutOff(16), true));
    }

    @Test
    void minorsNeedConsentBeforeTheyAreSelected() throws Exception {
        AcademyPlayer minor = register(staffA, u17A, bornForCutOff(15), false);
        AcademyPlayer withConsent = register(staffA, u17A, bornForCutOff(15), true);
        AcademySessionForm sf = new AcademySessionForm();
        sf.setTeamId(u17A);
        sf.setSessionDate(LocalDate.now(clock));
        sf.setType(AcademySessionType.TRAINING);
        AcademySession s = academy.createSession(staffA, sf, "127.0.0.1");

        BusinessRuleException e = assertThrows(BusinessRuleException.class,
                () -> academy.saveAttendance(staffA, s.getId(), List.of(minor.getId(), withConsent.getId()), null, "127.0.0.1"));
        assertTrue(e.getMessage().contains(minor.fullName()), e.getMessage());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM academy_attendance WHERE session_id = ?", Long.class, s.getId()));

        // absent is fine; the consented player may play
        academy.saveAttendance(staffA, s.getId(), List.of(withConsent.getId()), null, "127.0.0.1");
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM academy_attendance WHERE session_id = ? AND present = TRUE",
                Long.class, s.getId()));

        // consent recorded -> may be selected
        AcademyPlayerEditForm edit = new AcademyPlayerEditForm();
        edit.setTeamId(u17A);
        edit.setPosition(Position.DEF);
        edit.setGuardianName("Guardian T17A-SECRET");
        edit.setConsentGiven(true);
        edit.setConsentDate(LocalDate.now(clock));
        academy.update(staffA, minor.getId(), edit, "127.0.0.1");
        academy.saveAttendance(staffA, s.getId(), List.of(minor.getId(), withConsent.getId()), null, "127.0.0.1");
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM academy_attendance WHERE session_id = ? AND present = TRUE",
                Long.class, s.getId()));
        assertTrue(queries.consentMissing().stream().noneMatch(c -> c.sessionId() == s.getId()));
        // attendance % on the file
        assertEquals(100, academy.playerFile(staffA, minor.getId()).attendancePercent());
    }

    // ===================================================================== promotion

    @Test
    void promotionRules() throws Exception {
        // under 16: not possible
        AcademyPlayer young = register(staffA, u17A, LocalDate.now(clock).minusYears(15).minusMonths(2), true);
        assertNotNull(academy.playerFile(directorA, young.getId()).promoteBlock());
        AcademyPromoteForm pf = new AcademyPromoteForm();
        pf.setNationalId("T17A-" + System.nanoTime() % 1_000_000_000);
        pf.setShirtNumber(freeShirt());
        assertThrows(BusinessRuleException.class, () -> academy.promote(directorA, young.getId(), pf, "127.0.0.1"));

        // 16 or 17 without consent: not possible
        AcademyPlayer minor = register(staffA, u17A, bornForCutOff(16), false);
        assertTrue(academy.age(minor.getDateOfBirth()) >= 16 && academy.age(minor.getDateOfBirth()) < 18);
        assertThrows(BusinessRuleException.class, () -> academy.promote(directorA, minor.getId(), pf, "127.0.0.1"));

        // with consent, by the DIRECTOR only -> PENDING registration, academy PROMOTED, "Academy graduate of"
        AcademyPlayer ready = register(staffA, u17A, bornForCutOff(16), true);
        assertThrows(AccessDeniedException.class, () -> academy.promote(staffA, ready.getId(), pf, "127.0.0.1"));
        Player pro = academy.promote(directorA, ready.getId(), pf, "127.0.0.1");
        assertEquals("PENDING", jdbc.queryForObject("SELECT status FROM players WHERE id = ?", String.class, pro.getId()));
        assertEquals(CLUB_A, jdbc.queryForObject("SELECT club_id FROM players WHERE id = ?", Integer.class, pro.getId()));
        assertEquals(ready.getDateOfBirth(), jdbc.queryForObject("SELECT date_of_birth FROM players WHERE id = ?", LocalDate.class, pro.getId()));
        assertEquals("PROMOTED", jdbc.queryForObject("SELECT status FROM academy_players WHERE id = ?", String.class, ready.getId()));
        assertNotNull(jdbc.queryForObject("SELECT MAX(to_date) FROM academy_history h JOIN academy_players p ON p.club_id = h.club_id "
                + "WHERE p.id = ? AND h.to_date IS NOT NULL", LocalDate.class, ready.getId()));
        String clubName = jdbc.queryForObject("SELECT name FROM clubs WHERE id = ?", String.class, CLUB_A);
        assertEquals(clubName, academy.graduateOf(pro.getId()));
        String approvals = mvc.perform(get("/admin/player-approvals").session(login("admin"))).andReturn().getResponse().getContentAsString();
        assertTrue(approvals.contains("Academy graduate of " + clubName), "approval screen shows the academy");
        // twice: not possible
        assertThrows(BusinessRuleException.class, () -> academy.promote(directorA, ready.getId(), pf, "127.0.0.1"));
    }

    private int freeShirt() {
        for (int n = 99; n > 1; n--) {
            Long used = jdbc.queryForObject("SELECT COUNT(*) FROM players WHERE club_id = ? AND shirt_number = ? "
                    + "AND status IN ('PENDING','ACTIVE','INJURED','SUSPENDED')", Long.class, CLUB_A, n);
            if (used == 0) {
                return n;
            }
        }
        throw new IllegalStateException("no free shirt number");
    }

    // ===================================================================== age fraud

    @Test
    void ageFraudIsDetectedAndShownToTheAdmin() throws Exception {
        int n = SEQ.incrementAndGet();
        String first = "Fraud" + n;
        String last = "Checker" + n;
        academy.register(staffA, form(u20A, first, last, bornForCutOff(18), true), "127.0.0.1");
        // the same name at another club with a younger date of birth
        AcademyService.Registered second = academy.register(staffB, form(u17B, first, last, bornForCutOff(15), true), "127.0.0.1");
        assertFalse(second.fraudWarnings().isEmpty());
        // the same name again with the same birth date at club A is NOT fraud against itself, but against the club B record
        int warnings = jdbc.queryForObject("SELECT COUNT(*) FROM academy_fraud_warnings WHERE academy_player_id = ?", Integer.class,
                second.player().getId());
        assertTrue(warnings >= 1);

        // a professional with the same name and another birth date (demo player Abel Tesfaye, 1999)
        AcademyService.Registered pro = academy.register(staffA, form(u17A, "Abel", "Tesfaye", bornForCutOff(16), true), "127.0.0.1");
        assertTrue(pro.fraudWarnings().stream().anyMatch(w -> w.contains("professional")), pro.fraudWarnings().toString());

        // the admin sees it; the alert lists it until reviewed
        AcademyService.AdminOverview o = academy.adminOverview(admin);
        Integer warningId = o.fraud().stream().filter(w -> w.getPlayer().getId().equals(second.player().getId())).findFirst()
                .orElseThrow().getId();
        assertTrue(queries.fraudOpen().stream().anyMatch(f -> f.warningId() == warningId));
        assertThrows(BusinessRuleException.class, () -> academy.reviewFraud(admin, warningId, "x", "127.0.0.1"));
        academy.reviewFraud(admin, warningId, "Birth certificates checked with both clubs", "127.0.0.1");
        assertTrue(queries.fraudOpen().stream().noneMatch(f -> f.warningId() == warningId));
        assertThrows(AccessDeniedException.class, () -> academy.reviewFraud(staffA, warningId, "Checked by the club", "127.0.0.1"));
    }

    // ===================================================================== access, encryption, access log

    @Test
    void minorsDataIsProtected() throws Exception {
        AcademyPlayer p = register(staffA, u17A, bornForCutOff(15), true);
        String name = p.fullName();

        // guardian data encrypted at rest
        String raw = jdbc.queryForObject("SELECT guardian_name_encrypted FROM academy_players WHERE id = ?", String.class, p.getId());
        String rawPhone = jdbc.queryForObject("SELECT guardian_phone_encrypted FROM academy_players WHERE id = ?", String.class, p.getId());
        assertTrue(raw.startsWith("v1:"));
        assertFalse(raw.contains("T17A-SECRET") || rawPhone.contains("911"));
        assertEquals("Guardian T17A-SECRET", crypto.decrypt(raw));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE new_value LIKE '%T17A-SECRET%' OR new_value LIKE '%911 000%'",
                Long.class));
        assertThrows(IllegalStateException.class, () -> new AcademyCrypto("dGVzdC1vbmx5LWFjYWRlbXkta2V5LTMyLWJ5dGVzISE=",
                "dGVzdC1vbmx5LWFjYWRlbXkta2V5LTMyLWJ5dGVzISE=", ""));
        // birth certificate in the private folder
        String path = jdbc.queryForObject("SELECT birth_document_path FROM academy_players WHERE id = ?", String.class, p.getId());
        assertTrue(path.startsWith("academy/"), path);

        // service level: own club staff and director yes; everybody else 403 / aggregates only
        assertEquals("Guardian T17A-SECRET", academy.playerFile(staffA, p.getId()).player().getGuardianName());
        assertNotNull(academy.playerFile(directorA, p.getId()));
        assertThrows(AccessDeniedException.class, () -> academy.playerFile(staffB, p.getId()));
        assertThrows(AccessDeniedException.class, () -> academy.playerFile(managerA, p.getId()));
        assertThrows(AccessDeniedException.class, () -> academy.playerFile(playerUser, p.getId()));
        assertThrows(AccessDeniedException.class, () -> academy.playerFile(admin, p.getId()));
        assertThrows(AccessDeniedException.class, () -> academy.playerFile(gov, p.getId()));
        assertThrows(AccessDeniedException.class, () -> academy.dashboard(managerA));
        assertThrows(AccessDeniedException.class, () -> academy.adminOverview(gov));
        assertThrows(AccessDeniedException.class, () -> academy.governmentCounts(admin));
        assertTrue(academy.adminOverview(admin).clubs().stream().anyMatch(c -> c.clubId() == CLUB_A && c.u17() >= 1));
        assertTrue(academy.governmentCounts(gov).totalPlayers() >= 1);

        // access log: CREATE (register), VIEW (file), DOWNLOAD
        academy.document(staffA, p.getId(), "birth");
        for (String action : List.of("CREATE", "VIEW", "DOWNLOAD")) {
            assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM academy_access_log WHERE academy_player_id = ? AND action = ?",
                    Long.class, p.getId(), action) >= 1, action);
        }
        assertThrows(Exception.class, () -> jdbc.update("DELETE FROM academy_access_log WHERE academy_player_id = ?", p.getId()));

        // HTTP: other club 403, manager / player 403, admin sees no guardian data, public pages show no youth name
        assertEquals(200, mvc.perform(get("/academy/player/" + p.getId()).session(login(staffA.getUsername()))).andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/academy/player/" + p.getId()).session(login(staffB.getUsername()))).andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/academy/player/" + p.getId() + "/document/birth").session(login(staffB.getUsername())))
                .andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/academy/dashboard").session(login(managerA.getUsername()))).andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/academy/dashboard").session(login(playerUser.getUsername()))).andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/admin/academy").session(login("gov"))).andReturn().getResponse().getStatus());
        String adminPage = mvc.perform(get("/admin/academy").session(login("admin"))).andReturn().getResponse().getContentAsString();
        assertFalse(adminPage.contains("T17A-SECRET"));
        assertFalse(adminPage.contains(name), "admin page names a youth player without a fraud warning");
        String govPage = mvc.perform(get("/government/academy").session(login("gov"))).andReturn().getResponse().getContentAsString();
        assertFalse(govPage.contains(name));
        for (String url : List.of("/club/" + CLUB_A, "/players", "/stats", "/", "/clubs")) {
            String html = mvc.perform(get(url)).andReturn().getResponse().getContentAsString();
            assertFalse(html.contains(name), "youth name on " + url);
            assertFalse(html.contains("T17A-SECRET"), "guardian on " + url);
        }
        assertTrue(mvc.perform(get("/uploads/" + path)).andReturn().getResponse().getStatus() != 200);
    }

    @Test
    void evaluationsAndPublicYouthResults() throws Exception {
        AcademyPlayer p = register(staffA, u20A, bornForCutOff(18), true);
        AcademyEvaluationForm e = new AcademyEvaluationForm();
        e.setEvalDate(LocalDate.now(clock));
        e.setTechnical(8);
        e.setTactical(7);
        e.setPhysical(6);
        e.setMental(9);
        academy.evaluate(staffA, p.getId(), e, "127.0.0.1");
        AcademyService.PlayerFile f = academy.playerFile(staffA, p.getId());
        assertEquals(new BigDecimal("7.5"), f.evaluations().list().get(0).average());
        assertEquals(75, f.evaluations().bar(f.evaluations().list().get(0)));
        assertThrows(AccessDeniedException.class, () -> academy.evaluate(staffB, p.getId(), e, "127.0.0.1"));

        AcademySessionForm m = new AcademySessionForm();
        m.setTeamId(u20A);
        m.setSessionDate(LocalDate.now(clock).minusDays(1));
        m.setType(AcademySessionType.MATCH);
        m.setOpponent("T17A Youth Opponent");
        m.setScore("3-1");
        academy.createSession(staffA, m, "127.0.0.1");
        String club = mvc.perform(get("/club/" + CLUB_A)).andReturn().getResponse().getContentAsString();
        assertTrue(club.contains("T17A Youth Opponent") && club.contains("3-1"), "youth result is public");

        // licensing: the demo clubs have 2 academy teams this season
        LicensingService.Check c = licensing.checks(CLUB_A).stream().filter(x -> x.label().contains("academy teams")).findFirst().orElseThrow();
        assertTrue(c.ok(), c.detail());
    }

    // ===================================================================== training compensation

    @Test
    void trainingCompensationSplitAddsUpExactly() {
        var shares = TrainingCompensationService.split(new BigDecimal("50000.00"),
                new java.util.LinkedHashMap<>(java.util.Map.of(1, 730L)), java.util.Map.of(1, "A"));
        assertEquals(new BigDecimal("50000.00"), shares.get(0).amount());
        java.util.Map<Integer, Long> days = new java.util.LinkedHashMap<>();
        days.put(1, 1000L);
        days.put(2, 1000L);
        days.put(3, 1000L);
        var three = TrainingCompensationService.split(new BigDecimal("100.00"), days, java.util.Map.of(1, "A", 2, "B", 3, "C"));
        assertEquals(new BigDecimal("100.00"), three.stream().map(TrainingCompensationService.Share::amount).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @Test
    void trainingCompensationIsBookedInsideTheApproval() {
        // a 20-year-old professional at club 4 who trained 2 years at the club 4 academy and 1 year at the club 5 academy
        int n = SEQ.incrementAndGet();
        String first = "Comp" + n;
        String last = "Graduate" + n;
        LocalDate dob = LocalDate.now(clock).minusYears(20);
        int player = insert("INSERT INTO players (first_name, last_name, date_of_birth, national_id, position, shirt_number, club_id, status) "
                + "VALUES (?, ?, ?, ?, 'MID', NULL, ?, 'ACTIVE')", first, last, dob, "T17A-C-" + System.nanoTime(), CLUB_A);
        String key = AcademyService.personKey(first, last, dob);
        String nameKey = AcademyService.nameKey(first, last);
        LocalDate start = LocalDate.now(clock).minusYears(5);
        jdbc.update("INSERT INTO academy_history (person_key, name_key, club_id, from_date, to_date) VALUES (?, ?, ?, ?, ?)",
                key, nameKey, CLUB_B, start, start.plusDays(365));
        jdbc.update("INSERT INTO academy_history (person_key, name_key, club_id, from_date, to_date) VALUES (?, ?, ?, ?, ?)",
                key, nameKey, CLUB_A, start.plusDays(365), start.plusDays(365 + 730));
        // buying club 3 (no academy history there); club 3 director requests
        UserPrincipal buyer = user(Role.DIRECTOR, 3, null);
        int transfer = insert("INSERT INTO transfers (player_id, from_club_id, to_club_id, fee, transfer_date, status, player_decision, "
                + "seller_decision, requested_by, proposed_monthly_wage, proposed_start_date, proposed_end_date) "
                + "VALUES (?, ?, 3, 1000000, ?, 'PENDING', 'ACCEPTED', 'ACCEPTED', ?, 50000, ?, ?)",
                player, CLUB_A, LocalDate.now(clock), buyer.getId(), LocalDate.now(clock), LocalDate.now(clock).plusYears(2));

        // the approval page shows it before approving
        TrainingCompensationService.Plan plan = approvals.compensationPlan(transfer);
        assertTrue(plan.applies());
        assertEquals(new BigDecimal("50000.00"), plan.total());                    // 5 % of 1,000,000
        assertEquals(2, plan.shares().size());
        BigDecimal toA = plan.shares().stream().filter(s -> s.clubId() == CLUB_A).findFirst().orElseThrow().amount();
        BigDecimal toB = plan.shares().stream().filter(s -> s.clubId() == CLUB_B).findFirst().orElseThrow().amount();
        assertEquals(new BigDecimal("50000.00"), toA.add(toB));
        // 730 of 1095 days at club 4 = 33,333.33 + the left-over cent (most days); 365 days at club 5 = 16,666.66
        assertEquals(new BigDecimal("33333.34"), toA);
        assertEquals(new BigDecimal("16666.66"), toB);

        // apply() outside a transaction is refused: it only runs inside the approval
        assertThrows(IllegalTransactionStateException.class, () -> compensation.apply(null, transfer, 3, BigDecimal.TEN, null, 1, "ip"));

        approvals.approve(transfer, admin, "127.0.0.1");
        assertEquals("APPROVED", jdbc.queryForObject("SELECT status FROM transfers WHERE id = ?", String.class, transfer));
        BigDecimal incomeA = jdbc.queryForObject("SELECT SUM(amount) FROM incomes WHERE reference = ? AND club_id = ?", BigDecimal.class,
                "TCOMP-" + transfer, CLUB_A);
        BigDecimal incomeB = jdbc.queryForObject("SELECT SUM(amount) FROM incomes WHERE reference = ? AND club_id = ?", BigDecimal.class,
                "TCOMP-" + transfer, CLUB_B);
        assertEquals(0, incomeA.compareTo(toA));
        assertEquals(0, incomeB.compareTo(toB));
        BigDecimal expense = jdbc.queryForObject("SELECT amount FROM expenses WHERE club_id = 3 AND description LIKE ?", BigDecimal.class,
                "Training compensation%transfer #" + transfer + ")");
        assertEquals(0, expense.compareTo(new BigDecimal("50000.00")));
        // no history -> nothing for an older player / other transfers
        assertNull(jdbc.queryForObject("SELECT SUM(amount) FROM incomes WHERE reference = 'TCOMP-0'", BigDecimal.class));
    }
}
