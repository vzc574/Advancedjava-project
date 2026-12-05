package et.epl;

import et.epl.dto.FitnessTestForm;
import et.epl.dto.MatchSheetForm;
import et.epl.dto.MedicalClearanceForm;
import et.epl.dto.MedicalRecordForm;
import et.epl.entity.MedicalRecord;
import et.epl.entity.enums.FitnessTestType;
import et.epl.entity.enums.InjurySeverity;
import et.epl.entity.enums.MedicalRecordType;
import et.epl.entity.enums.Role;
import et.epl.security.UserPrincipal;
import et.epl.service.BusinessRuleException;
import et.epl.service.LicensingService;
import et.epl.service.MatchResultService;
import et.epl.service.medical.MedicalCrypto;
import et.epl.service.medical.MedicalService;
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

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Stage 16B on the real MySQL: the medical access table (every role, allowed and 403), encryption at rest, the medical
 * access log, INJURED / ACTIVE only through medical staff, the pre-season checkup rule on the match sheet and in
 * licensing. Own players (higher ids than the demo squads) in clubs 4 and 5 (no other test counts their squads),
 * own MEDICAL / MANAGER / DIRECTOR / PLAYER users, fixtures in season 2098/99. The demo players of clubs 4 and 5 have a
 * cleared checkup (db/demo V13_1).
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class Stage16bMedicalTest {

    /** BCrypt of "1234" (as the demo users). */
    private static final String HASH = "$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6";
    private static final int CLUB_A = 4;
    private static final int CLUB_B = 5;
    private static final String SECRET = "Grade 2 hamstring strain T16B-SECRET";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired JdbcTemplate jdbc;
    @Autowired MedicalService medical;
    @Autowired MedicalCrypto crypto;
    @Autowired MatchResultService results;
    @Autowired LicensingService licensing;
    @Autowired MockMvc mvc;
    @Autowired Clock clock;

    private UserPrincipal medA;
    private UserPrincipal medB;
    private UserPrincipal managerA;
    private UserPrincipal directorA;
    private UserPrincipal admin;
    private UserPrincipal gov;
    private UserPrincipal playerUser;
    private UserPrincipal otherPlayerUser;
    private final List<Integer> squadA = new ArrayList<>();
    private final List<Integer> squadB = new ArrayList<>();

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
        String username = "t16b" + role.name().toLowerCase() + SEQ.incrementAndGet();
        int id = insert("INSERT INTO users (username, password_hash, full_name, role, club_id, player_id) VALUES (?, ?, ?, ?, ?, ?)",
                username, HASH, "Test " + username, role.name(), clubId, playerId);
        return new UserPrincipal(id, username, "x", "Test " + username, role, clubId, null, playerId, true, true);
    }

    private int player(int clubId, String position) {
        int n = SEQ.incrementAndGet();
        return insert("INSERT INTO players (first_name, last_name, date_of_birth, national_id, position, shirt_number, club_id, status) "
                + "VALUES (?, ?, '2000-01-01', ?, ?, ?, ?, 'ACTIVE')", "Med" + n, "Tester" + n, "T16B-" + n + "-" + System.nanoTime(),
                position, n % 99 + 1, clubId);
    }

    private MockHttpSession login(String username) throws Exception {
        return (MockHttpSession) mvc.perform(formLogin("/login").user(username).password("1234"))
                .andReturn().getRequest().getSession(false);
    }

    private String status(int playerId) {
        return jdbc.queryForObject("SELECT status FROM players WHERE id = ?", String.class, playerId);
    }

    private long accessLogs(int playerId, String action) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM medical_access_log WHERE player_id = ? AND action = ?", Long.class,
                playerId, action);
    }

    private MedicalRecordForm injury(String bodyPart) {
        MedicalRecordForm f = new MedicalRecordForm();
        f.setType(MedicalRecordType.INJURY);
        f.setRecordDate(LocalDate.now(clock).minusDays(2));
        f.setBodyPart(bodyPart);
        f.setSeverity(InjurySeverity.MODERATE);
        f.setDiagnosis(SECRET);
        f.setTreatment("Physio 3x per week");
        f.setExpectedReturn(LocalDate.now(clock).plusDays(10));
        return f;
    }

    /** A cleared pre-season CHECKUP for the player (through the service, as the medical staff does it). */
    private void checkup(UserPrincipal med, int playerId) {
        MedicalRecordForm f = new MedicalRecordForm();
        f.setType(MedicalRecordType.CHECKUP);
        f.setRecordDate(LocalDate.now(clock).minusDays(1));
        MedicalRecord r = medical.createRecord(med, playerId, f, "127.0.0.1");
        MedicalClearanceForm c = new MedicalClearanceForm();
        c.setRecordId(r.getId());
        c.setNote("Pre-season checkup passed");
        medical.clear(med, playerId, c, "127.0.0.1");
    }

    private static byte[] png() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    @BeforeAll
    void setUp() {
        String[] positions = {"GK", "DEF", "DEF", "DEF", "DEF", "MID", "MID", "MID", "FWD", "FWD", "FWD", "MID"};
        for (String pos : positions) {
            squadA.add(player(CLUB_A, pos));
            squadB.add(player(CLUB_B, pos));
        }
        medA = user(Role.MEDICAL, CLUB_A, null);
        medB = user(Role.MEDICAL, CLUB_B, null);
        managerA = user(Role.MANAGER, CLUB_A, null);
        directorA = user(Role.DIRECTOR, CLUB_A, null);
        playerUser = user(Role.PLAYER, CLUB_A, squadA.get(1));
        otherPlayerUser = user(Role.PLAYER, CLUB_A, squadA.get(2));
        Integer adminId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'admin'", Integer.class);
        Integer govId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'gov'", Integer.class);
        admin = new UserPrincipal(adminId, "admin", "x", "Admin", Role.ADMIN, null, null, null, true, true);
        gov = new UserPrincipal(govId, "gov", "x", "Gov", Role.GOVERNMENT, null, null, null, true, true);
    }

    // ===================================================================== injury -> INJURED, clearance -> ACTIVE

    @Test
    void injurySetsInjuredAndOnlyAClearanceSetsActive() {
        int p = squadA.get(3);
        MedicalRecord r = medical.createRecord(medA, p, injury("Hamstring"), "127.0.0.1");
        assertEquals("INJURED", status(p));
        // availability fields: body part + expected return, never the diagnosis
        assertEquals("Hamstring", jdbc.queryForObject("SELECT injury_description FROM players WHERE id = ?", String.class, p));
        assertEquals(1, accessLogs(p, "CREATE"));

        // a correction does not make the player available
        MedicalRecordForm edit = injury("Hamstring (left)");
        medical.updateRecord(medA, r.getId(), edit, "127.0.0.1");
        assertEquals("INJURED", status(p));
        assertEquals(1, accessLogs(p, "UPDATE"));

        // a NOT cleared clearance keeps him injured
        MedicalClearanceForm no = new MedicalClearanceForm();
        no.setRecordId(r.getId());
        no.setCleared(false);
        medical.clear(medA, p, no, "127.0.0.1");
        assertEquals("INJURED", status(p));

        // the clearance: ACTIVE again, actual return set, availability fields emptied
        MedicalClearanceForm yes = new MedicalClearanceForm();
        yes.setRecordId(r.getId());
        medical.clear(medA, p, yes, "127.0.0.1");
        assertEquals("ACTIVE", status(p));
        assertEquals(LocalDate.now(clock), jdbc.queryForObject("SELECT actual_return FROM medical_records WHERE id = ?",
                LocalDate.class, r.getId()));
        assertNull(jdbc.queryForObject("SELECT injury_description FROM players WHERE id = ?", String.class, p));
        // the same injury cannot be cleared twice
        assertThrows(BusinessRuleException.class, () -> medical.clear(medA, p, yes, "127.0.0.1"));

        // the manager cannot change INJURED / ACTIVE: there is no such endpoint and no service for it
        assertThrows(AccessDeniedException.class, () -> medical.createRecord(managerA, p, injury("Knee"), "127.0.0.1"));
        assertThrows(AccessDeniedException.class, () -> medical.clear(managerA, p, yes, "127.0.0.1"));
        assertThrows(AccessDeniedException.class, () -> medical.clear(directorA, p, yes, "127.0.0.1"));
    }

    // ===================================================================== encryption at rest

    @Test
    void diagnosisAndTreatmentAreEncryptedAtRest() {
        int p = squadA.get(4);
        MedicalRecord r = medical.createRecord(medA, p, injury("Ankle"), "127.0.0.1");
        String raw = jdbc.queryForObject("SELECT diagnosis_encrypted FROM medical_records WHERE id = ?", String.class, r.getId());
        String rawTreatment = jdbc.queryForObject("SELECT treatment_encrypted FROM medical_records WHERE id = ?", String.class, r.getId());
        assertTrue(raw.startsWith("v1:"), raw);
        assertFalse(raw.contains("hamstring") || raw.contains("SECRET"), "plain text in the database");
        assertFalse(rawTreatment.contains("Physio"));
        assertEquals(SECRET, crypto.decrypt(raw));
        // the same text encrypts differently every time (random IV)
        assertFalse(crypto.encrypt(SECRET).equals(crypto.encrypt(SECRET)));
        // and the medical staff reads it decrypted
        assertTrue(medical.playerFile(medA, p).records().stream().anyMatch(x -> SECRET.equals(x.getDiagnosis())));
        // the audit log never has the diagnosis
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE new_value LIKE '%T16B-SECRET%' "
                + "OR old_value LIKE '%T16B-SECRET%'", Long.class));
        // the integrity key cannot decrypt it: a different key
        assertThrows(IllegalStateException.class, () -> new MedicalCrypto(
                "dGVzdC1vbmx5LW1lZGljYWwta2V5LTMyLWJ5dGVzISE=", "dGVzdC1vbmx5LW1lZGljYWwta2V5LTMyLWJ5dGVzISE="));
    }

    // ===================================================================== the access table (service layer)

    @Test
    void everyRowOfTheAccessTable() {
        int p = squadA.get(1);                       // playerUser
        MedicalRecord r = medical.createRecord(medA, p, injury("Groin"), "127.0.0.1");

        // MEDICAL own club: everything; other club's medical staff: 403
        assertEquals(SECRET, medical.playerFile(medA, p).records().get(0).getDiagnosis());
        assertTrue(accessLogs(p, "VIEW") >= 1);
        assertThrows(AccessDeniedException.class, () -> medical.playerFile(medB, p));
        assertThrows(AccessDeniedException.class, () -> medical.createRecord(medB, p, injury("Knee"), "127.0.0.1"));
        assertThrows(AccessDeniedException.class, () -> medical.updateRecord(medB, r.getId(), injury("Knee"), "127.0.0.1"));
        FitnessTestForm ft = new FitnessTestForm();
        ft.setPlayerId(p);
        ft.setTestDate(LocalDate.now(clock));
        ft.setTestType(FitnessTestType.SPRINT_30M);
        ft.setValue(new BigDecimal("4.12"));
        medical.addFitnessTest(medA, ft, "127.0.0.1");
        assertThrows(AccessDeniedException.class, () -> medical.addFitnessTest(medB, ft, "127.0.0.1"));

        // PLAYER: own records (with diagnosis), own tests, own clearances, the access log; nobody else's
        MedicalService.OwnMedical own = medical.own(playerUser);
        assertEquals(p, own.player().getId());
        assertTrue(own.records().stream().anyMatch(x -> SECRET.equals(x.getDiagnosis())));
        assertEquals(1, own.fitness().size());
        assertTrue(own.accessLog().stream().anyMatch(l -> l.getUser().getId().equals(medA.getId())), "player sees who accessed");
        assertTrue(medical.own(otherPlayerUser).records().stream().noneMatch(x -> SECRET.equals(x.getDiagnosis())));
        assertThrows(AccessDeniedException.class, () -> medical.playerFile(playerUser, p));
        assertThrows(AccessDeniedException.class, () -> medical.createRecord(playerUser, p, injury("Knee"), "127.0.0.1"));

        // MANAGER: availability only (no diagnosis / treatment fields exist in it); no file, no costs
        MedicalService.Availability a = medical.availability(managerA).stream().filter(x -> x.playerId() == p).findFirst().orElseThrow();
        assertFalse(a.available());
        assertTrue(a.bodyPart() != null && !a.bodyPart().isBlank());
        assertEquals(LocalDate.now(clock).plusDays(10), a.expectedReturn());
        assertFalse(a.toString().contains("T16B-SECRET"));
        assertThrows(AccessDeniedException.class, () -> medical.playerFile(managerA, p));
        assertThrows(AccessDeniedException.class, () -> medical.medicalCosts(managerA));

        // DIRECTOR: availability + MEDICAL costs of the own club
        jdbc.update("INSERT INTO expenses (club_id, category, description, amount, payment_method, requested_by, status) "
                + "VALUES (?, 'MEDICAL', 'MRI scan, 1 player T16B', 8500, 'BANK', ?, 'PENDING')", CLUB_A, medA.getId());
        assertFalse(medical.availability(directorA).isEmpty());
        assertTrue(medical.medicalCosts(directorA).stream().anyMatch(c -> c.description().contains("T16B")));
        assertThrows(AccessDeniedException.class, () -> medical.playerFile(directorA, p));

        // ADMIN: aggregates only; no file
        MedicalService.AdminOverview o = medical.adminOverview(admin);
        assertTrue(o.checkups().stream().anyMatch(c -> c.clubId() == CLUB_A));
        assertFalse(o.toString().contains("T16B-SECRET"));
        assertThrows(AccessDeniedException.class, () -> medical.playerFile(admin, p));
        assertThrows(AccessDeniedException.class, () -> medical.availability(admin));

        // GOVERNMENT: nothing
        assertThrows(AccessDeniedException.class, () -> medical.adminOverview(gov));
        assertThrows(AccessDeniedException.class, () -> medical.availability(gov));
        assertThrows(AccessDeniedException.class, () -> medical.playerFile(gov, p));
        assertThrows(AccessDeniedException.class, () -> medical.own(gov));
    }

    // ===================================================================== the access table (HTTP)

    @Test
    void pagesShowOnlyWhatTheRoleMaySee() throws Exception {
        int p = squadA.get(1);
        medical.createRecord(medA, p, injury("Calf"), "127.0.0.1");

        String file = mvc.perform(get("/medical/player/" + p).session(login(medA.getUsername())))
                .andReturn().getResponse().getContentAsString();
        assertTrue(file.contains("T16B-SECRET"), "medical staff sees the diagnosis");
        assertEquals(403, mvc.perform(get("/medical/player/" + p).session(login(medB.getUsername()))).andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/medical/player/" + p).session(login(managerA.getUsername()))).andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/medical/dashboard").session(login("admin"))).andReturn().getResponse().getStatus());

        String availability = mvc.perform(get("/manager/availability").session(login(managerA.getUsername())))
                .andReturn().getResponse().getContentAsString();
        assertTrue(availability.contains("Calf"));
        assertFalse(availability.contains("T16B-SECRET"), "manager sees a diagnosis");
        assertFalse(availability.contains("Physio"), "manager sees a treatment");

        String director = mvc.perform(get("/director/availability").session(login(directorA.getUsername())))
                .andReturn().getResponse().getContentAsString();
        assertFalse(director.contains("T16B-SECRET"));

        String adminPage = mvc.perform(get("/admin/medical").session(login("admin"))).andReturn().getResponse().getContentAsString();
        assertFalse(adminPage.contains("T16B-SECRET"));
        String name = jdbc.queryForObject("SELECT CONCAT(first_name, ' ', last_name) FROM players WHERE id = ?", String.class, p);
        assertFalse(adminPage.contains(name), "admin sees player names");

        String own = mvc.perform(get("/player/medical").session(login(playerUser.getUsername())))
                .andReturn().getResponse().getContentAsString();
        assertTrue(own.contains("T16B-SECRET"));
        assertTrue(own.contains(medA.getFullName()), "player sees who accessed his data");

        assertEquals(403, mvc.perform(get("/admin/medical").session(login("gov"))).andReturn().getResponse().getStatus());
        String publicProfile = mvc.perform(get("/players/" + p)).andReturn().getResponse().getContentAsString();
        assertFalse(publicProfile.contains("T16B-SECRET"));
        assertFalse(publicProfile.contains("Physio"));
    }

    // ===================================================================== documents

    @Test
    void documentsArePrivateAndEveryDownloadIsLogged() throws Exception {
        int p = squadA.get(1);
        MedicalRecord r = medical.createRecord(medA, p, injury("Shoulder"), "127.0.0.1");
        MockHttpSession med = login(medA.getUsername());
        mvc.perform(multipart("/medical/records/" + r.getId() + "/documents").file(new MockMultipartFile("file", "scan.png",
                "image/png", png())).param("playerId", String.valueOf(p)).session(med).with(csrf()));
        Integer docId = jdbc.queryForObject("SELECT MAX(id) FROM medical_documents WHERE record_id = ?", Integer.class, r.getId());
        String path = jdbc.queryForObject("SELECT file_path FROM medical_documents WHERE id = ?", String.class, docId);
        assertTrue(path.startsWith("medical/"), "not in the private folder: " + path);

        long before = accessLogs(p, "DOWNLOAD");
        assertEquals(200, mvc.perform(get("/medical/documents/" + docId).session(med)).andReturn().getResponse().getStatus());
        assertEquals(200, mvc.perform(get("/player/medical/documents/" + docId).session(login(playerUser.getUsername())))
                .andReturn().getResponse().getStatus());
        assertEquals(before + 2, accessLogs(p, "DOWNLOAD"));

        // everyone else: 403 (other club's doctor, another player, manager, admin) or the login page (anonymous)
        assertEquals(403, mvc.perform(get("/medical/documents/" + docId).session(login(medB.getUsername()))).andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/player/medical/documents/" + docId).session(login(otherPlayerUser.getUsername())))
                .andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/medical/documents/" + docId).session(login(managerA.getUsername()))).andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/medical/documents/" + docId).session(login("admin"))).andReturn().getResponse().getStatus());
        assertEquals(302, mvc.perform(get("/medical/documents/" + docId)).andReturn().getResponse().getStatus());
        assertTrue(mvc.perform(get("/uploads/" + path)).andReturn().getResponse().getStatus() != 200, "document is public");
        assertEquals(before + 2, accessLogs(p, "DOWNLOAD"));
    }

    // ===================================================================== checkup rule

    @Test
    void checkupRuleOnTheMatchSheetAndInLicensing() {
        // club B: every player except the last one gets a cleared pre-season checkup
        for (int i = 0; i < squadB.size() - 1; i++) {
            checkup(medB, squadB.get(i));
        }
        int unchecked = squadB.get(squadB.size() - 1);
        assertTrue(medical.withValidCheckup(List.of(squadB.get(0))).contains(squadB.get(0)));
        assertFalse(medical.withValidCheckup(List.of(unchecked)).contains(unchecked));

        // licensing: club B = 14 demo + 11 of the 12 new players checked (> 90 %) -> OK; club A (12 new without) -> not OK
        MedicalService.CheckupShare share = medical.checkupShare(CLUB_B);
        assertTrue(share.missing().stream().anyMatch(x -> x.getId() == unchecked));
        assertTrue(share.missing().stream().noneMatch(x -> squadB.subList(0, squadB.size() - 1).contains(x.getId())));
        LicensingService.Check b = licensing.checks(CLUB_B).stream().filter(c -> c.label().contains("checkup")).findFirst().orElseThrow();
        assertTrue(b.ok(), b.detail());
        assertTrue(b.detail().contains(share.valid() + " of " + share.squad()), b.detail());
        LicensingService.Check a = licensing.checks(CLUB_A).stream().filter(c -> c.label().contains("checkup")).findFirst().orElseThrow();
        assertFalse(a.ok(), a.detail());

        // club A gets checkups too, so the match sheet only fails for the unchecked club B player
        squadA.forEach(id -> checkup(medA, id));     // (injured club A players may be selected: only a warning)
        LocalDateTime yesterday = LocalDateTime.now(clock).minusDays(1).withHour(16).withMinute(0).withSecond(0).withNano(0);
        int fixtureId = insert("INSERT INTO fixtures (season, week, home_club_id, away_club_id, stadium_id, match_date, status) "
                + "SELECT '2098/99', 1, ?, ?, stadium_id, ?, 'SCHEDULED' FROM clubs WHERE id = 1", CLUB_A, CLUB_B, yesterday);

        MatchSheetForm form = sheet();
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> results.save(fixtureId, form, admin, "127.0.0.1"));
        String uncheckedName = jdbc.queryForObject("SELECT CONCAT(first_name, ' ', last_name) FROM players WHERE id = ?",
                String.class, unchecked);
        assertTrue(e.getMessage().contains(uncheckedName), e.getMessage());
        assertEquals("SCHEDULED", jdbc.queryForObject("SELECT status FROM fixtures WHERE id = ?", String.class, fixtureId));

        // admin override with a reason: saved, warning, audit entry
        MatchSheetForm withOverride = sheet();
        withOverride.setCheckupOverride("Checkup done today, papers follow");
        MatchResultService.SaveResult r = results.save(fixtureId, withOverride, admin, "127.0.0.1");
        assertTrue(r.warnings().stream().anyMatch(w -> w.contains("checkup")), r.warnings().toString());
        assertEquals("PLAYED", jdbc.queryForObject("SELECT status FROM fixtures WHERE id = ?", String.class, fixtureId));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE table_name = 'fixtures' AND record_id = ? "
                + "AND new_value LIKE '%checkupOverride%'", Long.class, fixtureId));
    }

    private MatchSheetForm sheet() {
        MatchSheetForm f = new MatchSheetForm();
        f.setHomeScore(0);
        f.setAwayScore(0);
        f.setAttendance(1000);
        f.setHome(lineup(squadA));
        f.setAway(lineup(squadB));
        return f;
    }

    private static List<MatchSheetForm.LineupRow> lineup(List<Integer> ids) {
        List<MatchSheetForm.LineupRow> rows = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            MatchSheetForm.LineupRow row = new MatchSheetForm.LineupRow();
            row.setPlayerId(ids.get(i));
            row.setRole(i < 11 ? "STARTER" : "SUB");
            row.setMinutes(i < 11 ? 90 : 20);
            rows.add(row);
        }
        return rows;
    }

    // ===================================================================== access log + retention

    @Test
    void accessLogHasEveryActionAndRetentionOnlyLists() {
        int p = squadA.get(5);
        MedicalRecord r = medical.createRecord(medA, p, injury("Back"), "127.0.0.1");
        medical.playerFile(medA, p);
        medical.updateRecord(medA, r.getId(), injury("Lower back"), "127.0.0.1");
        assertTrue(accessLogs(p, "CREATE") >= 1);
        assertTrue(accessLogs(p, "VIEW") >= 1);
        assertTrue(accessLogs(p, "UPDATE") >= 1);
        // the log is insert only for the application user
        assertThrows(Exception.class, () -> jdbc.update("DELETE FROM medical_access_log WHERE player_id = ?", p));

        // a player who left 6 years ago: listed for review, not deleted
        int former = player(CLUB_A, "MID");
        MedicalRecordForm old = injury("Knee");
        old.setRecordDate(LocalDate.now(clock).minusYears(6));
        old.setExpectedReturn(null);
        MedicalRecord oldRecord = medical.createRecord(medA, former, old, "127.0.0.1");
        jdbc.update("UPDATE players SET status = 'RELEASED', club_id = NULL WHERE id = ?", former);
        assertTrue(medical.pastRetention(CLUB_A).stream().anyMatch(x -> x.record().getId().equals(oldRecord.getId())),
                "a record 6 years after the player left must be listed (retention 5 years)");
        assertTrue(medical.retentionReview().getOrDefault(CLUB_A, 0) >= 1);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM medical_records WHERE id = ?", Long.class, oldRecord.getId()));
    }
}
