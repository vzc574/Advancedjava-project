package et.epl.service.medical;

import et.epl.dto.FitnessTestForm;
import et.epl.dto.MedicalClearanceForm;
import et.epl.dto.MedicalRecordForm;
import et.epl.entity.FitnessTest;
import et.epl.entity.MedicalAccessLog;
import et.epl.entity.MedicalClearance;
import et.epl.entity.MedicalDocument;
import et.epl.entity.MedicalRecord;
import et.epl.entity.Player;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.FitnessTestType;
import et.epl.entity.enums.InjurySeverity;
import et.epl.entity.enums.MedicalAccessAction;
import et.epl.entity.enums.MedicalRecordType;
import et.epl.entity.enums.PlayerStatus;
import et.epl.entity.enums.Role;
import et.epl.repository.ClubRepository;
import et.epl.repository.FitnessTestRepository;
import et.epl.repository.MedicalAccessLogRepository;
import et.epl.repository.MedicalClearanceRepository;
import et.epl.repository.MedicalDocumentRepository;
import et.epl.repository.MedicalRecordRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import et.epl.service.AuditJson;
import et.epl.service.AuditService;
import et.epl.service.BusinessRuleException;
import et.epl.service.ImageStorageService;
import et.epl.service.Msg;
import et.epl.service.SettingsService;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Stage 16B: player medical records and fitness - THE access rules (checked here, never only in the controllers):
 * <pre>
 *  MEDICAL (own club)   everything of the own club's players; create / update records, tests, clearances, documents
 *  PLAYER               own records (read-only), own fitness tests, own clearances, who accessed his data
 *  MANAGER (own club)   availability only: available / unavailable, body part, expected return
 *  DIRECTOR (own club)  same as the manager + the club's MEDICAL expenses (costs)
 *  ADMIN                aggregate injury counts per club + checkup / clearance status, never a diagnosis
 *  GOVERNMENT / public  nothing personal (the public profile shows AVAILABLE / UNAVAILABLE only)
 * </pre>
 * Everything else is answered with AccessDeniedException (403). Every view, create, update and download of a personal
 * record is written to medical_access_log (separate from audit_log); the audit_log entries never contain a diagnosis.
 * An injury, illness or surgery makes the player INJURED; only a medical clearance makes him ACTIVE again.
 */
@Service
public class MedicalService {

    static final Set<PlayerStatus> SQUAD = EnumSet.of(PlayerStatus.ACTIVE, PlayerStatus.INJURED, PlayerStatus.SUSPENDED);

    private final MedicalRecordRepository recordRepository;
    private final MedicalDocumentRepository documentRepository;
    private final FitnessTestRepository fitnessRepository;
    private final MedicalClearanceRepository clearanceRepository;
    private final MedicalAccessLogRepository accessLogRepository;
    private final PlayerRepository playerRepository;
    private final UserRepository userRepository;
    private final ClubRepository clubRepository;
    private final ImageStorageService storage;
    private final SettingsService settings;
    private final AuditService auditService;
    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    public MedicalService(MedicalRecordRepository recordRepository, MedicalDocumentRepository documentRepository,
                          FitnessTestRepository fitnessRepository, MedicalClearanceRepository clearanceRepository,
                          MedicalAccessLogRepository accessLogRepository, PlayerRepository playerRepository,
                          UserRepository userRepository, ClubRepository clubRepository, ImageStorageService storage,
                          SettingsService settings, AuditService auditService, DataSource dataSource, Clock clock) {
        this.recordRepository = recordRepository;
        this.documentRepository = documentRepository;
        this.fitnessRepository = fitnessRepository;
        this.clearanceRepository = clearanceRepository;
        this.accessLogRepository = accessLogRepository;
        this.playerRepository = playerRepository;
        this.userRepository = userRepository;
        this.clubRepository = clubRepository;
        this.storage = storage;
        this.settings = settings;
        this.auditService = auditService;
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
        this.clock = clock;
    }

    // ================================================================== access checks

    /** MEDICAL user of a club. */
    private static void requireMedical(UserPrincipal u) {
        if (u == null || u.getRole() != Role.MEDICAL || u.getClubId() == null) {
            throw new AccessDeniedException("Medical staff only");
        }
    }

    /** A player of the medical user's OWN club (403 for another club's player). */
    private Player ownClubPlayer(UserPrincipal u, Integer playerId) {
        requireMedical(u);
        Player p = playerRepository.findById(playerId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.userManagement.playerNotFound")));
        if (p.getClub() == null || !p.getClub().getId().equals(u.getClubId())) {
            throw new AccessDeniedException("Player of another club");
        }
        return p;
    }

    /** A record written by the medical user's own club. */
    private MedicalRecord ownClubRecord(UserPrincipal u, Integer recordId) {
        requireMedical(u);
        MedicalRecord r = recordRepository.findFull(recordId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.medical.recordNotFound")));
        if (!r.getClub().getId().equals(u.getClubId())) {
            throw new AccessDeniedException("Record of another club");
        }
        return r;
    }

    private void log(UserPrincipal u, Integer playerId, Integer recordId, MedicalAccessAction action) {
        MedicalAccessLog l = new MedicalAccessLog();
        l.setUser(userRepository.getReferenceById(u.getId()));
        l.setPlayer(playerRepository.getReferenceById(playerId));
        l.setRecordId(recordId);
        l.setAction(action);
        accessLogRepository.save(l);
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    // ================================================================== checkups (also used by match sheet / licensing)

    /** The players (of these ids) with a valid pre-season checkup today. */
    @Transactional(readOnly = true)
    public Set<Integer> withValidCheckup(Collection<Integer> playerIds) {
        if (playerIds.isEmpty()) {
            return Set.of();
        }
        LocalDate today = today();
        return new HashSet<>(clearanceRepository.withValidCheckup(playerIds,
                today.minusMonths(settings.medicalCheckupMonths()), today));
    }

    /** Checkup share of a club's squad (licensing). */
    public record CheckupShare(int squad, int valid, int percent, List<Player> missing) {
    }

    @Transactional(readOnly = true)
    public CheckupShare checkupShare(Integer clubId) {
        List<Player> squad = playerRepository.findByClubIdAndStatusInOrderByLastNameAscFirstNameAsc(clubId, SQUAD);
        Set<Integer> valid = withValidCheckup(squad.stream().map(Player::getId).toList());
        List<Player> missing = squad.stream().filter(p -> !valid.contains(p.getId())).toList();
        int percent = squad.isEmpty() ? 100 : (int) Math.floor(valid.size() * 100.0 / squad.size());
        return new CheckupShare(squad.size(), valid.size(), percent, missing);
    }

    // ================================================================== MEDICAL: dashboard

    public record RetentionRow(MedicalRecord record, LocalDate lastActivity, LocalDate keepUntil) {
    }

    public record Dashboard(List<MedicalRecord> injured, List<MedicalRecord> returningThisWeek, List<MedicalRecord> overdue,
                            List<Player> withoutCheckup, List<RetentionRow> pastRetention, List<Player> squad, LocalDate today) {
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard(UserPrincipal u) {
        requireMedical(u);
        LocalDate today = today();
        List<MedicalRecord> open = recordRepository.findOpenByClub(u.getClubId()).stream()
                .filter(r -> r.getPlayer().getClub() != null && r.getPlayer().getClub().getId().equals(u.getClubId())).toList();
        List<MedicalRecord> week = open.stream().filter(r -> r.getExpectedReturn() != null
                && !r.getExpectedReturn().isBefore(today) && !r.getExpectedReturn().isAfter(today.plusDays(7))).toList();
        List<MedicalRecord> overdue = open.stream().filter(r -> r.getExpectedReturn() != null
                && r.getExpectedReturn().isBefore(today)).toList();
        CheckupShare share = checkupShare(u.getClubId());
        List<Player> squad = playerRepository.findByClubIdAndStatusInOrderByLastNameAscFirstNameAsc(u.getClubId(), SQUAD);
        return new Dashboard(open, week, overdue, share.missing(), pastRetention(u.getClubId()), squad, today);
    }

    /**
     * Records of players who left the club whose last activity (record date, return, last correction) is older than the
     * retention period. Only LISTED for review: nothing is deleted automatically.
     */
    @Transactional(readOnly = true)
    public List<RetentionRow> pastRetention(Integer clubId) {
        int years = settings.medicalRetentionYears();
        LocalDate limit = today().minusYears(years);
        List<RetentionRow> rows = new ArrayList<>();
        for (MedicalRecord r : recordRepository.findOfFormerPlayers(clubId)) {
            LocalDate last = r.getRecordDate();
            if (r.getActualReturn() != null && r.getActualReturn().isAfter(last)) {
                last = r.getActualReturn();
            }
            if (r.getUpdatedAt() != null && r.getUpdatedAt().toLocalDate().isAfter(last)) {
                last = r.getUpdatedAt().toLocalDate();
            }
            if (last.isBefore(limit)) {
                rows.add(new RetentionRow(r, last, last.plusYears(years)));
            }
        }
        return rows;
    }

    /**
     * Monthly retention review (MedicalRetentionScheduler): per club the number of records past retention, written to the
     * audit log as a reminder (counts only, no personal data). The MEDICAL dashboard lists the records for review;
     * nothing is deleted automatically.
     */
    @Transactional
    public Map<Integer, Integer> retentionReview() {
        Map<Integer, Integer> due = new LinkedHashMap<>();
        for (var club : clubRepository.findAll(org.springframework.data.domain.Sort.by("id"))) {
            int n = pastRetention(club.getId()).size();
            if (n > 0) {
                due.put(club.getId(), n);
                auditService.log(null, AuditAction.VIEW, "medical_records", club.getId(), null,
                        AuditJson.of("retentionReview", n, "years", settings.medicalRetentionYears()), null);
            }
        }
        return due;
    }

    // ================================================================== MEDICAL: one player

    public record FitnessSeries(FitnessTestType type, List<FitnessTest> tests, BigDecimal max) {

        /** Bar width 0-100 % of a value relative to the best (max) value of this series. */
        public int bar(BigDecimal value) {
            if (max == null || max.signum() == 0) {
                return 0;
            }
            return value.multiply(BigDecimal.valueOf(100)).divide(max, 0, java.math.RoundingMode.HALF_UP).intValue();
        }
    }

    public record PlayerFile(Player player, List<MedicalRecord> records, Map<Integer, List<MedicalDocument>> documents,
                             List<MedicalClearance> clearances, List<FitnessSeries> fitness, boolean checkupValid) {
    }

    /** Everything of one own-club player (MEDICAL). Logged as VIEW. */
    @Transactional
    public PlayerFile playerFile(UserPrincipal u, Integer playerId) {
        Player p = ownClubPlayer(u, playerId);
        List<MedicalRecord> records = recordRepository.findByPlayerAndClub(playerId, u.getClubId());
        log(u, playerId, null, MedicalAccessAction.VIEW);
        return new PlayerFile(p, records, documents(records), clearanceRepository.findByPlayer(playerId),
                series(fitnessRepository.findByPlayer(playerId)), withValidCheckup(List.of(playerId)).contains(playerId));
    }

    private Map<Integer, List<MedicalDocument>> documents(List<MedicalRecord> records) {
        Map<Integer, List<MedicalDocument>> map = new LinkedHashMap<>();
        if (records.isEmpty()) {
            return map;
        }
        for (MedicalDocument d : documentRepository.findByRecords(records.stream().map(MedicalRecord::getId).toList())) {
            map.computeIfAbsent(d.getRecord().getId(), k -> new ArrayList<>()).add(d);
        }
        return map;
    }

    static List<FitnessSeries> series(List<FitnessTest> tests) {
        Map<FitnessTestType, List<FitnessTest>> byType = new EnumMap<>(FitnessTestType.class);
        for (FitnessTest t : tests) {
            byType.computeIfAbsent(t.getTestType(), k -> new ArrayList<>()).add(t);
        }
        List<FitnessSeries> out = new ArrayList<>();
        for (var e : byType.entrySet()) {
            BigDecimal max = e.getValue().stream().map(FitnessTest::getValue).reduce(BigDecimal.ZERO, BigDecimal::max);
            out.add(new FitnessSeries(e.getKey(), e.getValue(), max));
        }
        return out;
    }

    /** New record. INJURY / ILLNESS / SURGERY make the player INJURED (unavailable). Logged as CREATE. */
    @Transactional
    public MedicalRecord createRecord(UserPrincipal u, Integer playerId, MedicalRecordForm form, String ip) {
        Player p = ownClubPlayer(u, playerId);
        LocalDate today = today();
        if (form.getRecordDate().isAfter(today)) {
            throw new BusinessRuleException(Msg.t("validation.medical.date"));
        }
        boolean injury = form.getType() != MedicalRecordType.CHECKUP;
        if (injury && (form.getBodyPart() == null || form.getBodyPart().isBlank())) {
            throw new BusinessRuleException(Msg.t("error.medical.bodyPartRequired"));
        }
        if (form.getExpectedReturn() != null && form.getExpectedReturn().isBefore(form.getRecordDate())) {
            throw new BusinessRuleException(Msg.t("error.medical.returnBeforeDate"));
        }
        MedicalRecord r = new MedicalRecord();
        r.setPlayer(p);
        r.setClub(p.getClub());
        r.setType(form.getType());
        r.setRecordDate(form.getRecordDate());
        r.setBodyPart(blankToNull(form.getBodyPart()));
        r.setSeverity(injury ? form.getSeverity() : null);
        r.setDiagnosis(blankToNull(form.getDiagnosis()));
        r.setTreatment(blankToNull(form.getTreatment()));
        r.setExpectedReturn(injury ? form.getExpectedReturn() : null);
        r.setCreatedBy(userRepository.getReferenceById(u.getId()));
        r.setCreatedAt(LocalDateTime.now(clock));
        recordRepository.save(r);

        if (injury) {
            PlayerStatus before = p.getStatus();
            if (p.getStatus() == PlayerStatus.ACTIVE) {
                p.setStatus(PlayerStatus.INJURED);
            }
            syncAvailability(p);
            playerRepository.save(p);
            if (before != p.getStatus()) {
                auditService.log(u.getId(), AuditAction.UPDATE, "players", p.getId(), AuditJson.of("status", before),
                        AuditJson.of("status", p.getStatus(), "by", "medical record " + r.getId()), ip);
            }
        }
        // the audit log never contains the diagnosis or the treatment
        auditService.log(u.getId(), AuditAction.CREATE, "medical_records", r.getId(), null,
                AuditJson.of("playerId", playerId, "type", r.getType(), "severity", r.getSeverity()), ip);
        log(u, playerId, r.getId(), MedicalAccessAction.CREATE);
        return r;
    }

    /** Corrects a record of the own club (body part, severity, diagnosis, treatment, expected return). Logged as UPDATE. */
    @Transactional
    public void updateRecord(UserPrincipal u, Integer recordId, MedicalRecordForm form, String ip) {
        MedicalRecord r = ownClubRecord(u, recordId);
        if (form.getExpectedReturn() != null && form.getExpectedReturn().isBefore(r.getRecordDate())) {
            throw new BusinessRuleException(Msg.t("error.medical.returnBeforeDate"));
        }
        boolean injury = r.getType() != MedicalRecordType.CHECKUP;
        if (injury && (form.getBodyPart() == null || form.getBodyPart().isBlank())) {
            throw new BusinessRuleException(Msg.t("error.medical.bodyPartRequired"));
        }
        r.setBodyPart(blankToNull(form.getBodyPart()));
        r.setSeverity(injury ? form.getSeverity() : null);
        r.setDiagnosis(blankToNull(form.getDiagnosis()));
        r.setTreatment(blankToNull(form.getTreatment()));
        if (injury && r.getActualReturn() == null) {
            r.setExpectedReturn(form.getExpectedReturn());
        }
        r.setUpdatedAt(LocalDateTime.now(clock));
        recordRepository.save(r);
        Player p = r.getPlayer();
        if (r.isOpen() && p.getClub() != null && p.getClub().getId().equals(u.getClubId())) {
            syncAvailability(p);
            playerRepository.save(p);
        }
        auditService.log(u.getId(), AuditAction.UPDATE, "medical_records", r.getId(), null,
                AuditJson.of("playerId", p.getId(), "severity", r.getSeverity(), "fields", "medical content"), ip);
        log(u, p.getId(), r.getId(), MedicalAccessAction.UPDATE);
    }

    /**
     * The availability fields of the player (what manager, director and dashboards show): the body part and the latest
     * expected return of the open records - never the diagnosis.
     */
    private void syncAvailability(Player p) {
        List<MedicalRecord> open = recordRepository.findOpenByPlayer(p.getId());
        if (open.isEmpty()) {
            p.setInjuryDescription(null);
            p.setExpectedReturnDate(null);
            return;
        }
        MedicalRecord last = open.get(open.size() - 1);
        p.setInjuryDescription(last.getBodyPart());
        p.setExpectedReturnDate(open.stream().map(MedicalRecord::getExpectedReturn).filter(java.util.Objects::nonNull)
                .max(LocalDate::compareTo).orElse(null));
    }

    // ================================================================== clearances

    /**
     * A clearance. Linked to an open injury / illness / surgery and cleared: the record gets its actual return and, when
     * no other record is open, the player becomes ACTIVE (the ONLY way back from INJURED). Linked to a CHECKUP: the
     * pre-season checkup. Logged as CREATE.
     */
    @Transactional
    public MedicalClearance clear(UserPrincipal u, Integer playerId, MedicalClearanceForm form, String ip) {
        Player p = ownClubPlayer(u, playerId);
        LocalDate today = today();
        MedicalRecord record = null;
        if (form.getRecordId() != null) {
            record = ownClubRecord(u, form.getRecordId());
            if (!record.getPlayer().getId().equals(playerId)) {
                throw new BusinessRuleException(Msg.t("error.medical.recordNotFound"));
            }
            if (record.getType() != MedicalRecordType.CHECKUP && !record.isOpen()) {
                throw new BusinessRuleException(Msg.t("error.medical.alreadyReturned"));
            }
        }
        if (form.getValidUntil() != null && form.getValidUntil().isBefore(today)) {
            throw new BusinessRuleException(Msg.t("error.medical.validUntil"));
        }
        MedicalClearance c = new MedicalClearance();
        c.setPlayer(p);
        c.setRecord(record);
        c.setCleared(form.isCleared());
        c.setClearanceDate(today);
        c.setValidUntil(form.getValidUntil());
        c.setClearedBy(userRepository.getReferenceById(u.getId()));
        c.setNote(blankToNull(form.getNote()));
        clearanceRepository.save(c);

        PlayerStatus before = p.getStatus();
        if (form.isCleared() && record != null && record.isOpen()) {
            record.setActualReturn(today.isBefore(record.getRecordDate()) ? record.getRecordDate() : today);
            record.setUpdatedAt(LocalDateTime.now(clock));
            recordRepository.saveAndFlush(record);
            syncAvailability(p);
            if (p.getStatus() == PlayerStatus.INJURED && recordRepository.findOpenByPlayer(playerId).isEmpty()) {
                p.setStatus(PlayerStatus.ACTIVE);
            }
            playerRepository.save(p);
        }
        if (before != p.getStatus()) {
            auditService.log(u.getId(), AuditAction.UPDATE, "players", p.getId(), AuditJson.of("status", before),
                    AuditJson.of("status", p.getStatus(), "by", "medical clearance " + c.getId()), ip);
        }
        auditService.log(u.getId(), AuditAction.CREATE, "medical_clearances", c.getId(), null,
                AuditJson.of("playerId", playerId, "recordId", record == null ? null : record.getId(), "cleared", c.getCleared()), ip);
        log(u, playerId, record == null ? null : record.getId(), MedicalAccessAction.CREATE);
        return c;
    }

    // ================================================================== documents

    @Transactional
    public MedicalDocument addDocument(UserPrincipal u, Integer recordId, MultipartFile file, String ip) {
        MedicalRecord r = ownClubRecord(u, recordId);
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.imageStorage.pleaseChooseAFile"));
        }
        String key = storage.storeMedicalDocument(file);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        storage.deleteReceipt(key);
                    }
                }
            });
        }
        MedicalDocument d = new MedicalDocument();
        d.setRecord(r);
        d.setFilePath(key);
        d.setOriginalName(safeName(file.getOriginalFilename(), key));
        d.setUploadedBy(userRepository.getReferenceById(u.getId()));
        d.setUploadedAt(LocalDateTime.now(clock));
        documentRepository.save(d);
        auditService.log(u.getId(), AuditAction.CREATE, "medical_documents", d.getId(), null,
                AuditJson.of("recordId", recordId, "playerId", r.getPlayer().getId()), ip);
        log(u, r.getPlayer().getId(), recordId, MedicalAccessAction.CREATE);
        return d;
    }

    static String safeName(String original, String key) {
        String name = original == null ? "" : original.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_").trim();
        if (name.isEmpty()) {
            name = "document" + key.substring(key.lastIndexOf('.'));
        }
        return name.length() > 150 ? name.substring(name.length() - 150) : name;
    }

    public record DocumentFile(Resource resource, String contentType, String fileName) {
    }

    /** Download: MEDICAL of the record's club, or the player himself. Everyone else 403. Logged as DOWNLOAD. */
    @Transactional
    public DocumentFile download(UserPrincipal u, Integer documentId) {
        MedicalDocument d = documentRepository.findFull(documentId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.imageStorage.fileNotFound")));
        MedicalRecord r = d.getRecord();
        boolean medical = u.getRole() == Role.MEDICAL && u.getClubId() != null && u.getClubId().equals(r.getClub().getId());
        boolean self = u.getRole() == Role.PLAYER && u.getPlayerId() != null && u.getPlayerId().equals(r.getPlayer().getId());
        if (!medical && !self) {
            throw new AccessDeniedException("Not allowed to download this medical document");
        }
        log(u, r.getPlayer().getId(), r.getId(), MedicalAccessAction.DOWNLOAD);
        String key = d.getFilePath();
        return new DocumentFile(storage.loadReceipt(key), storage.receiptContentType(key), d.getOriginalName());
    }

    // ================================================================== fitness

    @Transactional
    public FitnessTest addFitnessTest(UserPrincipal u, FitnessTestForm form, String ip) {
        Player p = ownClubPlayer(u, form.getPlayerId());
        if (form.getTestDate().isAfter(today())) {
            throw new BusinessRuleException(Msg.t("validation.medical.date"));
        }
        FitnessTest t = new FitnessTest();
        t.setPlayer(p);
        t.setTestDate(form.getTestDate());
        t.setTestType(form.getTestType());
        t.setValue(form.getValue());
        t.setUnit(form.getTestType().getUnit());
        t.setRecordedBy(userRepository.getReferenceById(u.getId()));
        fitnessRepository.save(t);
        auditService.log(u.getId(), AuditAction.CREATE, "fitness_tests", t.getId(), null,
                AuditJson.of("playerId", p.getId(), "type", t.getTestType()), ip);
        log(u, p.getId(), null, MedicalAccessAction.CREATE);
        return t;
    }

    public record FitnessPage(List<Player> squad, List<FitnessTest> recent) {
    }

    /** The club's latest fitness results (MEDICAL). Each player shown is logged as VIEW. */
    @Transactional
    public FitnessPage fitness(UserPrincipal u) {
        requireMedical(u);
        List<FitnessTest> recent = fitnessRepository.findByClub(u.getClubId()).stream().limit(60).toList();
        recent.stream().map(t -> t.getPlayer().getId()).distinct().forEach(id -> log(u, id, null, MedicalAccessAction.VIEW));
        return new FitnessPage(playerRepository.findByClubIdAndStatusInOrderByLastNameAscFirstNameAsc(u.getClubId(), SQUAD), recent);
    }

    // ================================================================== PLAYER: own data

    public record OwnMedical(Player player, List<MedicalRecord> records, Map<Integer, List<MedicalDocument>> documents,
                             List<MedicalClearance> clearances, List<FitnessSeries> fitness, boolean checkupValid,
                             List<MedicalAccessLog> accessLog) {
    }

    /** The player's own data (read-only) and who accessed it. Logged as VIEW. */
    @Transactional
    public OwnMedical own(UserPrincipal u) {
        if (u == null || u.getRole() != Role.PLAYER || u.getPlayerId() == null) {
            throw new AccessDeniedException("Players only");
        }
        Integer playerId = u.getPlayerId();
        Player p = playerRepository.findById(playerId).orElseThrow();
        List<MedicalRecord> records = recordRepository.findByPlayer(playerId);
        log(u, playerId, null, MedicalAccessAction.VIEW);
        accessLogRepository.flush();
        return new OwnMedical(p, records, documents(records), clearanceRepository.findByPlayer(playerId),
                series(fitnessRepository.findByPlayer(playerId)), withValidCheckup(List.of(playerId)).contains(playerId),
                accessLogRepository.findByPlayer(playerId));
    }

    // ================================================================== MANAGER / DIRECTOR: availability only

    /** What the manager and the director see: NO diagnosis, treatment or documents. */
    public record Availability(Integer playerId, String name, Integer shirtNumber, boolean available, String bodyPart,
                               LocalDate expectedReturn) {
    }

    @Transactional(readOnly = true)
    public List<Availability> availability(UserPrincipal u) {
        if (u == null || (u.getRole() != Role.MANAGER && u.getRole() != Role.DIRECTOR) || u.getClubId() == null) {
            throw new AccessDeniedException("Club manager or director only");
        }
        List<Availability> out = new ArrayList<>();
        for (Player p : playerRepository.findByClubIdAndStatusInOrderByLastNameAscFirstNameAsc(u.getClubId(), SQUAD)) {
            boolean injured = p.getStatus() == PlayerStatus.INJURED;
            out.add(new Availability(p.getId(), p.getFirstName() + " " + p.getLastName(), p.getShirtNumber(), !injured,
                    injured ? p.getInjuryDescription() : null, injured ? p.getExpectedReturnDate() : null));
        }
        return out;
    }

    /** A MEDICAL expense of the club (director only). */
    public record MedicalCost(int expenseId, String description, BigDecimal amount, String status, LocalDateTime requested) {
    }

    @Transactional(readOnly = true)
    public List<MedicalCost> medicalCosts(UserPrincipal u) {
        if (u == null || u.getRole() != Role.DIRECTOR || u.getClubId() == null) {
            throw new AccessDeniedException("Club director only");
        }
        LocalDate from = settings.seasonStart();
        return jdbc.query("""
                SELECT id, description, amount, status, request_date FROM expenses
                WHERE club_id = :club AND category = 'MEDICAL' AND request_date >= :from
                ORDER BY request_date DESC
                """, new MapSqlParameterSource("club", u.getClubId()).addValue("from", from.atStartOfDay()),
                (rs, i) -> new MedicalCost(rs.getInt("id"), rs.getString("description"), rs.getBigDecimal("amount"),
                        rs.getString("status"), rs.getTimestamp("request_date").toLocalDateTime()));
    }

    // ================================================================== ADMIN: aggregates only

    public record InjuryCount(Integer clubId, String clubName, String bodyPart, InjurySeverity severity, long count) {
    }

    public record ClubCheckups(Integer clubId, String clubName, CheckupShare share) {
    }

    public record AdminOverview(String season, List<InjuryCount> injuries, List<ClubCheckups> checkups, int minPercent) {
    }

    @Transactional(readOnly = true)
    public AdminOverview adminOverview(UserPrincipal u) {
        if (u == null || u.getRole() != Role.ADMIN) {
            throw new AccessDeniedException("League admin only");
        }
        String season = settings.currentSeason();
        List<InjuryCount> injuries = new ArrayList<>();
        for (Object[] o : recordRepository.injuryCounts(settings.startOf(season), settings.endExclusiveOf(season))) {
            injuries.add(new InjuryCount((Integer) o[0], (String) o[1], o[2] == null ? "-" : (String) o[2],
                    (InjurySeverity) o[3], (Long) o[4]));
        }
        List<ClubCheckups> checkups = new ArrayList<>();
        clubRepository.findAll(org.springframework.data.domain.Sort.by("name"))
                .forEach(c -> checkups.add(new ClubCheckups(c.getId(), c.getName(), checkupShare(c.getId()))));
        return new AdminOverview(season, injuries, checkups, settings.medicalCheckupMinPercent());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
