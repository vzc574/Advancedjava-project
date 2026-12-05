package et.epl.service.academy;

import et.epl.dto.AcademyEvaluationForm;
import et.epl.dto.AcademyPlayerEditForm;
import et.epl.dto.AcademyPlayerForm;
import et.epl.dto.AcademyPromoteForm;
import et.epl.dto.AcademySessionForm;
import et.epl.dto.AcademyTeamForm;
import et.epl.dto.PlayerRegistrationForm;
import et.epl.entity.AcademyAccessLog;
import et.epl.entity.AcademyAttendance;
import et.epl.entity.AcademyEvaluation;
import et.epl.entity.AcademyFraudWarning;
import et.epl.entity.AcademyHistory;
import et.epl.entity.AcademyPlayer;
import et.epl.entity.AcademySession;
import et.epl.entity.AcademyTeam;
import et.epl.entity.Player;
import et.epl.entity.User;
import et.epl.entity.enums.AcademyAccessAction;
import et.epl.entity.enums.AcademyPlayerStatus;
import et.epl.entity.enums.AcademySessionType;
import et.epl.entity.enums.AgeGroup;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.Role;
import et.epl.repository.AcademyAccessLogRepository;
import et.epl.repository.AcademyAttendanceRepository;
import et.epl.repository.AcademyEvaluationRepository;
import et.epl.repository.AcademyFraudWarningRepository;
import et.epl.repository.AcademyHistoryRepository;
import et.epl.repository.AcademyPlayerRepository;
import et.epl.repository.AcademyQueries;
import et.epl.repository.AcademySessionRepository;
import et.epl.repository.AcademyTeamRepository;
import et.epl.repository.ClubRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import et.epl.service.AuditJson;
import et.epl.service.AuditService;
import et.epl.service.BusinessRuleException;
import et.epl.service.ImageStorageService;
import et.epl.service.Msg;
import et.epl.service.PlayerRegistrationService;
import et.epl.service.SettingsService;
import et.epl.service.ViewDates;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Stage 17A: the youth academy. MOST ACADEMY PLAYERS ARE MINORS - the rules are checked here, never only in a controller:
 * <pre>
 *  ACADEMY (own club)   teams, youth players, evaluations, sessions, attendance, documents
 *  DIRECTOR (own club)  the same + promotion to the first team
 *  ADMIN                counts per club and age group, compliance, age-fraud warnings (to review)
 *  GOVERNMENT           counts only
 *  MANAGER / PLAYER / public   nothing personal (public: team count and youth results only)
 * </pre>
 * Everything else is answered with AccessDeniedException (403). Every view, create, update and download of a youth
 * player's personal record is written to academy_access_log (INSERT only). Guardian data is encrypted (AES-GCM) and never
 * written to the audit log.
 */
@Service
public class AcademyService {

    private final AcademyTeamRepository teamRepository;
    private final AcademyPlayerRepository playerRepository;
    private final AcademyEvaluationRepository evaluationRepository;
    private final AcademySessionRepository sessionRepository;
    private final AcademyAttendanceRepository attendanceRepository;
    private final AcademyHistoryRepository historyRepository;
    private final AcademyFraudWarningRepository fraudRepository;
    private final AcademyAccessLogRepository accessLogRepository;
    private final AcademyQueries queries;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final PlayerRegistrationService registrationService;
    private final ImageStorageService storage;
    private final SettingsService settings;
    private final AuditService auditService;
    private final Clock clock;

    public AcademyService(AcademyTeamRepository teamRepository, AcademyPlayerRepository playerRepository,
                          AcademyEvaluationRepository evaluationRepository, AcademySessionRepository sessionRepository,
                          AcademyAttendanceRepository attendanceRepository, AcademyHistoryRepository historyRepository,
                          AcademyFraudWarningRepository fraudRepository, AcademyAccessLogRepository accessLogRepository,
                          AcademyQueries queries, ClubRepository clubRepository, UserRepository userRepository,
                          PlayerRegistrationService registrationService, ImageStorageService storage,
                          SettingsService settings, AuditService auditService, Clock clock) {
        this.teamRepository = teamRepository;
        this.playerRepository = playerRepository;
        this.evaluationRepository = evaluationRepository;
        this.sessionRepository = sessionRepository;
        this.attendanceRepository = attendanceRepository;
        this.historyRepository = historyRepository;
        this.fraudRepository = fraudRepository;
        this.accessLogRepository = accessLogRepository;
        this.queries = queries;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.registrationService = registrationService;
        this.storage = storage;
        this.settings = settings;
        this.auditService = auditService;
        this.clock = clock;
    }

    // ================================================================== keys (no names in academy_history)

    /** Normalised name: lower case, accents removed, single spaces. */
    static String normalise(String first, String last) {
        String s = (first.trim() + " " + last.trim()).toLowerCase(Locale.ROOT);
        s = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return s.replaceAll("\\s+", " ");
    }

    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** person_key = SHA-256 of "normalised name|date of birth". */
    public static String personKey(String first, String last, LocalDate dateOfBirth) {
        return sha256(normalise(first, last) + "|" + dateOfBirth);
    }

    public static String nameKey(String first, String last) {
        return sha256(normalise(first, last));
    }

    // ================================================================== access checks

    /** ACADEMY or DIRECTOR of a club. */
    private static void requireStaff(UserPrincipal u) {
        if (u == null || (u.getRole() != Role.ACADEMY && u.getRole() != Role.DIRECTOR) || u.getClubId() == null) {
            throw new AccessDeniedException("Academy staff or club director only");
        }
    }

    private AcademyPlayer ownPlayer(UserPrincipal u, Integer academyPlayerId) {
        requireStaff(u);
        AcademyPlayer p = playerRepository.findFull(academyPlayerId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.academy.playerNotFound")));
        if (!p.getClub().getId().equals(u.getClubId())) {
            throw new AccessDeniedException("Youth player of another club");
        }
        return p;
    }

    private AcademyTeam ownTeam(UserPrincipal u, Integer teamId) {
        requireStaff(u);
        AcademyTeam t = teamRepository.findFull(teamId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.academy.teamNotFound")));
        if (!t.getClub().getId().equals(u.getClubId())) {
            throw new AccessDeniedException("Team of another club");
        }
        return t;
    }

    private AcademySession ownSession(UserPrincipal u, Integer sessionId) {
        requireStaff(u);
        AcademySession s = sessionRepository.findFull(sessionId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.academy.sessionNotFound")));
        if (!s.getTeam().getClub().getId().equals(u.getClubId())) {
            throw new AccessDeniedException("Session of another club");
        }
        return s;
    }

    private void log(UserPrincipal u, Integer academyPlayerId, AcademyAccessAction action) {
        AcademyAccessLog l = new AcademyAccessLog();
        l.setUser(userRepository.getReferenceById(u.getId()));
        l.setPlayer(playerRepository.getReferenceById(academyPlayerId));
        l.setAction(action);
        accessLogRepository.save(l);
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Age in full years today. */
    public int age(LocalDate dateOfBirth) {
        return Period.between(dateOfBirth, today()).getYears();
    }

    public boolean minor(AcademyPlayer p) {
        return age(p.getDateOfBirth()) < 18;
    }

    // ================================================================== dashboard and teams

    public record TeamRow(AcademyTeam team, long players) {
    }

    public record Dashboard(String season, List<TeamRow> teams, List<AcademyPlayer> players, List<AcademyPlayer> minorsWithoutConsent,
                            List<AcademySession> recentSessions, List<AcademyFraudWarning> fraudWarnings, Map<Integer, Integer> attendance,
                            int minTeams, LocalDate today) {
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard(UserPrincipal u) {
        requireStaff(u);
        String season = settings.currentSeason();
        List<AcademyPlayer> players = playerRepository.findByClub(u.getClubId());
        Map<Integer, Long> perTeam = new HashMap<>();
        players.stream().filter(p -> p.getStatus() == AcademyPlayerStatus.ACTIVE)
                .forEach(p -> perTeam.merge(p.getTeam().getId(), 1L, Long::sum));
        List<TeamRow> teams = teamRepository.findByClubAndSeason(u.getClubId(), season).stream()
                .map(t -> new TeamRow(t, perTeam.getOrDefault(t.getId(), 0L))).toList();
        List<AcademyPlayer> noConsent = players.stream()
                .filter(p -> p.getStatus() == AcademyPlayerStatus.ACTIVE && minor(p) && !p.isConsentGiven()).toList();
        List<AcademyFraudWarning> fraud = fraudRepository.findAllForAdmin().stream()
                .filter(w -> w.getClub().getId().equals(u.getClubId())).toList();
        return new Dashboard(season, teams, players, noConsent, sessionRepository.findByClub(u.getClubId()).stream().limit(10).toList(),
                fraud, attendanceRates(u.getClubId()), settings.academyMinTeams(), today());
    }

    /** Attendance % per youth player of the club (players without recorded sessions are missing). */
    Map<Integer, Integer> attendanceRates(Integer clubId) {
        Map<Integer, Integer> rates = new HashMap<>();
        for (Object[] r : attendanceRepository.ratesOfClub(clubId)) {
            long total = ((Number) r[1]).longValue();
            long present = r[2] == null ? 0 : ((Number) r[2]).longValue();
            rates.put((Integer) r[0], total == 0 ? 0 : (int) Math.round(present * 100.0 / total));
        }
        return rates;
    }

    public record TeamsPage(List<AcademyTeam> teams, List<User> coaches, String season) {
    }

    @Transactional(readOnly = true)
    public TeamsPage teams(UserPrincipal u) {
        requireStaff(u);
        return new TeamsPage(teamRepository.findByClub(u.getClubId()), coaches(u.getClubId()), settings.currentSeason());
    }

    /** ACADEMY users of the club (possible head coaches). */
    @Transactional(readOnly = true)
    public List<User> coaches(Integer clubId) {
        return userRepository.findAll().stream()
                .filter(x -> x.getRole() == Role.ACADEMY && x.getClub() != null && x.getClub().getId().equals(clubId))
                .toList();
    }

    @Transactional
    public AcademyTeam createTeam(UserPrincipal u, AcademyTeamForm form, String ip) {
        requireStaff(u);
        if (teamRepository.existsByClubIdAndAgeGroupAndSeason(u.getClubId(), form.getAgeGroup(), form.getSeason())) {
            throw new BusinessRuleException(Msg.t("error.academy.teamExists", form.getAgeGroup(), form.getSeason()));
        }
        AcademyTeam t = new AcademyTeam();
        t.setClub(clubRepository.getReferenceById(u.getClubId()));
        t.setAgeGroup(form.getAgeGroup());
        t.setSeason(form.getSeason());
        t.setHeadCoach(coach(u, form.getHeadCoachId()));
        teamRepository.saveAndFlush(t);
        auditService.log(u.getId(), AuditAction.CREATE, "academy_teams", t.getId(), null,
                AuditJson.of("ageGroup", t.getAgeGroup(), "season", t.getSeason(), "headCoachId", form.getHeadCoachId()), ip);
        return t;
    }

    private User coach(UserPrincipal u, Integer coachId) {
        if (coachId == null) {
            return null;
        }
        User c = userRepository.findById(coachId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.academy.coach")));
        if (c.getRole() != Role.ACADEMY || c.getClub() == null || !c.getClub().getId().equals(u.getClubId())) {
            throw new BusinessRuleException(Msg.t("error.academy.coach"));
        }
        return c;
    }

    // ================================================================== youth players

    public record Registered(AcademyPlayer player, List<String> fraudWarnings) {
    }

    /**
     * Registers a youth player: the team must be the club's, the player eligible for its age group (under the limit on
     * 1 January of the season year), the birth certificate is REQUIRED. Consent can be given now or later; a minor
     * without consent cannot be selected for a session. Possible age fraud is recorded for the league admin.
     */
    @Transactional
    public Registered register(UserPrincipal u, AcademyPlayerForm form, String ip) {
        AcademyTeam team = ownTeam(u, form.getTeamId());
        checkEligible(team, form.getDateOfBirth());
        if (form.getJoinedDate().isAfter(today())) {
            throw new BusinessRuleException(Msg.t("validation.academy.joined"));
        }
        if (!hasFile(form.getBirthDocument())) {
            throw new BusinessRuleException(Msg.t("error.academy.birthDocumentRequired"));
        }
        LocalDate consentDate = consentDate(form.isConsentGiven(), form.getConsentDate());
        String birthKey = storage.storeAcademyDocument(form.getBirthDocument());
        deleteOnRollback(birthKey);
        String consentKey = null;
        if (hasFile(form.getConsentDocument())) {
            consentKey = storage.storeAcademyDocument(form.getConsentDocument());
            deleteOnRollback(consentKey);
        }
        AcademyPlayer p = new AcademyPlayer();
        p.setClub(team.getClub());
        p.setTeam(team);
        p.setFirstName(form.getFirstName().trim());
        p.setLastName(form.getLastName().trim());
        p.setDateOfBirth(form.getDateOfBirth());
        p.setBirthDocumentPath(birthKey);
        p.setGuardianName(blankToNull(form.getGuardianName()));
        p.setGuardianPhone(blankToNull(form.getGuardianPhone()));
        p.setSchoolName(blankToNull(form.getSchoolName()));
        p.setPosition(form.getPosition());
        p.setJoinedDate(form.getJoinedDate());
        p.setStatus(AcademyPlayerStatus.ACTIVE);
        p.setConsentGiven(form.isConsentGiven());
        p.setConsentDate(consentDate);
        p.setConsentDocumentPath(consentKey);
        p.setCreatedAt(LocalDateTime.now(clock));
        playerRepository.saveAndFlush(p);

        // age-fraud check BEFORE the own history row is written
        List<String> fraud = fraudCheck(p);
        AcademyHistory h = new AcademyHistory();
        h.setPersonKey(personKey(p.getFirstName(), p.getLastName(), p.getDateOfBirth()));
        h.setNameKey(nameKey(p.getFirstName(), p.getLastName()));
        h.setClub(team.getClub());
        h.setFromDate(p.getJoinedDate());
        historyRepository.save(h);

        // the audit log has no guardian data and no school
        auditService.log(u.getId(), AuditAction.CREATE, "academy_players", p.getId(), null,
                AuditJson.of("teamId", team.getId(), "ageGroup", team.getAgeGroup(), "consent", p.isConsentGiven(),
                        "fraudWarnings", fraud.size()), ip);
        log(u, p.getId(), AcademyAccessAction.CREATE);
        return new Registered(p, fraud);
    }

    private void checkEligible(AcademyTeam team, LocalDate dateOfBirth) {
        if (!team.getAgeGroup().eligible(dateOfBirth, team.getSeason())) {
            throw new BusinessRuleException(Msg.t("error.academy.notEligible", team.getAgeGroup(),
                    AgeGroup.ageOnCutOff(dateOfBirth, team.getSeason()), ViewDates.date(AgeGroup.cutOff(team.getSeason())),
                    team.getAgeGroup().getLimit()));
        }
    }

    private LocalDate consentDate(boolean given, LocalDate date) {
        if (!given) {
            return null;
        }
        LocalDate d = date == null ? today() : date;
        if (d.isAfter(today())) {
            throw new BusinessRuleException(Msg.t("validation.academy.consentDate"));
        }
        return d;
    }

    /**
     * Same name with a different date of birth: at any club's academy now or before (academy_history and academy_players)
     * or as a professional (players). Each finding is stored as a warning for the league admin.
     */
    List<String> fraudCheck(AcademyPlayer p) {
        String personKey = personKey(p.getFirstName(), p.getLastName(), p.getDateOfBirth());
        List<String> details = new ArrayList<>();
        for (AcademyHistory h : historyRepository.findSameNameOtherPerson(nameKey(p.getFirstName(), p.getLastName()), personKey)) {
            details.add(Msg.t("academy.fraud.history", h.getClub().getName(), ViewDates.date(h.getFromDate())));
        }
        for (AcademyPlayer other : playerRepository.findSameName(p.getFirstName(), p.getLastName(), p.getId())) {
            if (!other.getDateOfBirth().equals(p.getDateOfBirth())) {
                details.add(Msg.t("academy.fraud.academy", other.getClub().getName(), ViewDates.date(other.getDateOfBirth())));
            }
        }
        for (String pro : queries.professionalsSameNameOtherBirth(p.getFirstName(), p.getLastName(), p.getDateOfBirth())) {
            details.add(Msg.t("academy.fraud.professional", pro));
        }
        List<String> distinct = details.stream().distinct().toList();
        for (String d : distinct) {
            AcademyFraudWarning w = new AcademyFraudWarning();
            w.setPlayer(p);
            w.setClub(p.getClub());
            w.setDetail(d.length() > 255 ? d.substring(0, 255) : d);
            w.setCreatedAt(LocalDateTime.now(clock));
            fraudRepository.save(w);
        }
        return distinct;
    }

    public record Evaluations(List<AcademyEvaluation> list, BigDecimal best) {

        /** Bar width 0-100 % of an evaluation's average against 10. */
        public int bar(AcademyEvaluation e) {
            return e.average().multiply(BigDecimal.TEN).setScale(0, RoundingMode.HALF_UP).intValue();
        }
    }

    public record AttendanceRow(AcademySession session, boolean present) {
    }

    public record PlayerFile(AcademyPlayer player, int age, boolean minor, boolean mayBeSelected, Evaluations evaluations,
                             List<AttendanceRow> attendance, Integer attendancePercent, List<AcademyFraudWarning> fraudWarnings,
                             List<AcademyTeam> teams, List<AcademyAccessLog> accessLog, boolean mayPromote, String promoteBlock) {
    }

    /** A youth player's personal record (ACADEMY / DIRECTOR of the club). Logged as VIEW. */
    @Transactional
    public PlayerFile playerFile(UserPrincipal u, Integer academyPlayerId) {
        AcademyPlayer p = ownPlayer(u, academyPlayerId);
        log(u, p.getId(), AcademyAccessAction.VIEW);
        accessLogRepository.flush();
        List<AcademyEvaluation> evals = evaluationRepository.findByPlayer(p.getId());
        BigDecimal best = evals.stream().map(AcademyEvaluation::average).reduce(BigDecimal.ZERO, BigDecimal::max);
        List<AttendanceRow> attendance = new ArrayList<>();
        Map<Integer, Boolean> mine = new HashMap<>();
        for (AcademySession s : sessionRepository.findByClub(u.getClubId())) {
            attendanceRepository.findBySessionIdAndPlayerId(s.getId(), p.getId()).ifPresent(a -> {
                attendance.add(new AttendanceRow(s, a.isPresent()));
                mine.put(s.getId(), a.isPresent());
            });
        }
        Integer percent = mine.isEmpty() ? null
                : (int) Math.round(mine.values().stream().filter(b -> b).count() * 100.0 / mine.size());
        boolean minor = minor(p);
        String block = promoteBlock(p);
        return new PlayerFile(p, age(p.getDateOfBirth()), minor, !minor || p.isConsentGiven(), new Evaluations(evals, best),
                attendance, percent, fraudRepository.findByPlayerId(p.getId()),
                teamRepository.findByClub(u.getClubId()), accessLogRepository.findByPlayer(p.getId()),
                u.getRole() == Role.DIRECTOR && block == null, block);
    }

    /** Why a promotion is not possible (null = possible). */
    String promoteBlock(AcademyPlayer p) {
        if (p.getStatus() != AcademyPlayerStatus.ACTIVE) {
            return Msg.t("error.academy.notActive");
        }
        int minAge = Math.max(settings.academyMinProAge(), PlayerRegistrationService.MIN_AGE);
        int age = age(p.getDateOfBirth());
        if (age < minAge) {
            return Msg.t("error.academy.tooYoungToPromote", age, minAge);
        }
        if (age < 18 && !p.isConsentGiven()) {
            return Msg.t("error.academy.consentForPromotion");
        }
        return null;
    }

    /** Team, position, guardian data, school, consent. Logged as UPDATE. */
    @Transactional
    public void update(UserPrincipal u, Integer academyPlayerId, AcademyPlayerEditForm form, String ip) {
        AcademyPlayer p = ownPlayer(u, academyPlayerId);
        if (p.getStatus() != AcademyPlayerStatus.ACTIVE) {
            throw new BusinessRuleException(Msg.t("error.academy.notActive"));
        }
        Integer oldTeam = p.getTeam().getId();
        if (!oldTeam.equals(form.getTeamId())) {
            AcademyTeam team = ownTeam(u, form.getTeamId());
            checkEligible(team, p.getDateOfBirth());
            p.setTeam(team);
        }
        boolean oldConsent = p.isConsentGiven();
        p.setPosition(form.getPosition());
        p.setGuardianName(blankToNull(form.getGuardianName()));
        p.setGuardianPhone(blankToNull(form.getGuardianPhone()));
        p.setSchoolName(blankToNull(form.getSchoolName()));
        p.setConsentGiven(form.isConsentGiven());
        p.setConsentDate(form.isConsentGiven() ? (oldConsent && form.getConsentDate() == null ? p.getConsentDate()
                : consentDate(true, form.getConsentDate())) : null);
        if (hasFile(form.getConsentDocument())) {
            String key = storage.storeAcademyDocument(form.getConsentDocument());
            deleteOnRollback(key);
            p.setConsentDocumentPath(key);
        }
        playerRepository.save(p);
        auditService.log(u.getId(), AuditAction.UPDATE, "academy_players", p.getId(),
                AuditJson.of("teamId", oldTeam, "consent", oldConsent),
                AuditJson.of("teamId", p.getTeam().getId(), "consent", p.isConsentGiven(), "fields", "guardian / school / position"), ip);
        log(u, p.getId(), AcademyAccessAction.UPDATE);
    }

    /** The player leaves the academy: status LEFT, history closed. */
    @Transactional
    public void leave(UserPrincipal u, Integer academyPlayerId, String ip) {
        AcademyPlayer p = ownPlayer(u, academyPlayerId);
        if (p.getStatus() != AcademyPlayerStatus.ACTIVE) {
            throw new BusinessRuleException(Msg.t("error.academy.notActive"));
        }
        p.setStatus(AcademyPlayerStatus.LEFT);
        playerRepository.save(p);
        closeHistory(p);
        auditService.log(u.getId(), AuditAction.UPDATE, "academy_players", p.getId(), AuditJson.of("status", "ACTIVE"),
                AuditJson.of("status", "LEFT"), ip);
        log(u, p.getId(), AcademyAccessAction.UPDATE);
    }

    private void closeHistory(AcademyPlayer p) {
        LocalDate today = today();
        for (AcademyHistory h : historyRepository.findOpen(personKey(p.getFirstName(), p.getLastName(), p.getDateOfBirth()),
                p.getClub().getId())) {
            h.setToDate(today.isBefore(h.getFromDate()) ? h.getFromDate() : today);
            historyRepository.save(h);
        }
    }

    // ================================================================== evaluations

    @Transactional
    public AcademyEvaluation evaluate(UserPrincipal u, Integer academyPlayerId, AcademyEvaluationForm form, String ip) {
        AcademyPlayer p = ownPlayer(u, academyPlayerId);
        if (form.getEvalDate().isAfter(today())) {
            throw new BusinessRuleException(Msg.t("validation.academy.evalDate"));
        }
        AcademyEvaluation e = new AcademyEvaluation();
        e.setPlayer(p);
        e.setEvalDate(form.getEvalDate());
        e.setCoach(userRepository.getReferenceById(u.getId()));
        e.setTechnical(form.getTechnical());
        e.setTactical(form.getTactical());
        e.setPhysical(form.getPhysical());
        e.setMental(form.getMental());
        e.setNotes(blankToNull(form.getNotes()));
        evaluationRepository.save(e);
        auditService.log(u.getId(), AuditAction.CREATE, "academy_evaluations", e.getId(), null,
                AuditJson.of("academyPlayerId", p.getId(), "average", e.average()), ip);
        log(u, p.getId(), AcademyAccessAction.CREATE);
        return e;
    }

    // ================================================================== sessions and attendance

    public record SessionsPage(List<AcademySession> sessions, List<AcademyTeam> teams) {
    }

    @Transactional(readOnly = true)
    public SessionsPage sessions(UserPrincipal u) {
        requireStaff(u);
        return new SessionsPage(sessionRepository.findByClub(u.getClubId()),
                teamRepository.findByClubAndSeason(u.getClubId(), settings.currentSeason()));
    }

    @Transactional
    public AcademySession createSession(UserPrincipal u, AcademySessionForm form, String ip) {
        AcademyTeam team = ownTeam(u, form.getTeamId());
        boolean match = form.getType() == AcademySessionType.MATCH;
        if (match && (form.getOpponent() == null || form.getOpponent().isBlank())) {
            throw new BusinessRuleException(Msg.t("error.academy.opponentRequired"));
        }
        if (form.getSessionDate().isAfter(today().plusYears(1))) {
            throw new BusinessRuleException(Msg.t("error.academy.sessionDate"));
        }
        AcademySession s = new AcademySession();
        s.setTeam(team);
        s.setSessionDate(form.getSessionDate());
        s.setType(form.getType());
        s.setOpponent(match ? form.getOpponent().trim() : null);
        s.setScore(match ? blankToNull(form.getScore()) : null);
        sessionRepository.save(s);
        auditService.log(u.getId(), AuditAction.CREATE, "academy_sessions", s.getId(), null,
                AuditJson.of("teamId", team.getId(), "type", s.getType(), "date", s.getSessionDate(), "score", s.getScore()), ip);
        return s;
    }

    public record AttendanceLine(AcademyPlayer player, boolean present, boolean recorded, boolean selectable) {
    }

    public record SessionPage(AcademySession session, List<AttendanceLine> lines) {
    }

    @Transactional(readOnly = true)
    public SessionPage session(UserPrincipal u, Integer sessionId) {
        AcademySession s = ownSession(u, sessionId);
        Map<Integer, AcademyAttendance> recorded = new HashMap<>();
        attendanceRepository.findBySession(sessionId).forEach(a -> recorded.put(a.getPlayer().getId(), a));
        List<AttendanceLine> lines = new ArrayList<>();
        for (AcademyPlayer p : playerRepository.findByTeamAndStatus(s.getTeam().getId(), AcademyPlayerStatus.ACTIVE)) {
            AcademyAttendance a = recorded.get(p.getId());
            lines.add(new AttendanceLine(p, a != null && a.isPresent(), a != null, consentOk(p, s.getSessionDate())));
        }
        return new SessionPage(s, lines);
    }

    /** A player under 18 on the session date needs consent given on or before that date. */
    boolean consentOk(AcademyPlayer p, LocalDate on) {
        boolean minorThen = Period.between(p.getDateOfBirth(), on).getYears() < 18;
        return !minorThen || (p.isConsentGiven() && p.getConsentDate() != null && !p.getConsentDate().isAfter(on));
    }

    /**
     * Records present / absent for every ACTIVE player of the team (and a match score). A minor without guardian consent
     * cannot be selected: the whole save is refused, naming the players.
     */
    @Transactional
    public int saveAttendance(UserPrincipal u, Integer sessionId, Collection<Integer> presentIds, String score, String ip) {
        AcademySession s = ownSession(u, sessionId);
        Set<Integer> present = presentIds == null ? Set.of() : Set.copyOf(presentIds);
        List<AcademyPlayer> team = playerRepository.findByTeamAndStatus(s.getTeam().getId(), AcademyPlayerStatus.ACTIVE);
        List<Integer> teamIds = team.stream().map(AcademyPlayer::getId).toList();
        if (!teamIds.containsAll(present)) {
            throw new AccessDeniedException("Player not in this team");
        }
        List<String> blocked = team.stream().filter(p -> present.contains(p.getId()) && !consentOk(p, s.getSessionDate()))
                .map(AcademyPlayer::fullName).toList();
        if (!blocked.isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.academy.consentMissing", String.join(", ", blocked)));
        }
        int n = 0;
        for (AcademyPlayer p : team) {
            AcademyAttendance a = attendanceRepository.findBySessionIdAndPlayerId(sessionId, p.getId()).orElseGet(() -> {
                AcademyAttendance x = new AcademyAttendance();
                x.setSession(s);
                x.setPlayer(p);
                return x;
            });
            a.setPresent(present.contains(p.getId()));
            attendanceRepository.save(a);
            n++;
        }
        if (s.getType() == AcademySessionType.MATCH && score != null) {
            if (!score.isBlank() && !score.trim().matches("\\d{1,2}-\\d{1,2}")) {
                throw new BusinessRuleException(Msg.t("validation.academy.score"));
            }
            s.setScore(blankToNull(score));
            sessionRepository.save(s);
        }
        auditService.log(u.getId(), AuditAction.UPDATE, "academy_sessions", sessionId, null,
                AuditJson.of("attendance", n, "present", present.size(), "score", s.getScore()), ip);
        return n;
    }

    // ================================================================== documents

    public record DocumentFile(Resource resource, String contentType, String fileName) {
    }

    /** Birth certificate ("birth") or consent document ("consent"); ACADEMY / DIRECTOR of the club. Logged as DOWNLOAD. */
    @Transactional
    public DocumentFile document(UserPrincipal u, Integer academyPlayerId, String which) {
        AcademyPlayer p = ownPlayer(u, academyPlayerId);
        String key = "consent".equals(which) ? p.getConsentDocumentPath() : p.getBirthDocumentPath();
        if (key == null) {
            throw new BusinessRuleException(Msg.t("error.imageStorage.fileNotFound"));
        }
        log(u, p.getId(), AcademyAccessAction.DOWNLOAD);
        String ext = key.substring(key.lastIndexOf('.'));
        return new DocumentFile(storage.loadReceipt(key), storage.receiptContentType(key),
                ("consent".equals(which) ? "consent-" : "birth-certificate-") + p.getId() + ext);
    }

    // ================================================================== promotion

    /**
     * DIRECTOR: promotes a youth player to the first team through the Stage 4 registration (status PENDING, pre-filled
     * with name, birth date and position); the contract follows on director/contracts as for every registration.
     * Only from the minimum professional age (setting, at least 16) and, for a minor, with guardian consent.
     */
    @Transactional
    public Player promote(UserPrincipal u, Integer academyPlayerId, AcademyPromoteForm form, String ip) {
        AcademyPlayer p = ownPlayer(u, academyPlayerId);
        if (u.getRole() != Role.DIRECTOR) {
            throw new AccessDeniedException("Only the club director promotes youth players");
        }
        String block = promoteBlock(p);
        if (block != null) {
            throw new BusinessRuleException(block);
        }
        PlayerRegistrationForm reg = new PlayerRegistrationForm();
        reg.setFirstName(p.getFirstName());
        reg.setLastName(p.getLastName());
        reg.setDateOfBirth(p.getDateOfBirth());
        reg.setNationalId(form.getNationalId());
        reg.setPosition(p.getPosition());
        reg.setShirtNumber(form.getShirtNumber());
        reg.setPreferredFoot(form.getPreferredFoot());
        Player pro = registrationService.register(u.getClubId(), reg, u.getId(), ip);
        p.setStatus(AcademyPlayerStatus.PROMOTED);
        p.setPromotedPlayer(pro);
        playerRepository.save(p);
        closeHistory(p);
        auditService.log(u.getId(), AuditAction.UPDATE, "academy_players", p.getId(), AuditJson.of("status", "ACTIVE"),
                AuditJson.of("status", "PROMOTED", "playerId", pro.getId()), ip);
        log(u, p.getId(), AcademyAccessAction.UPDATE);
        return pro;
    }

    /** "Academy graduate of <club>" for the admin's registration screen (null if not from an academy). */
    @Transactional(readOnly = true)
    public String graduateOf(Integer playerId) {
        return playerRepository.findByPromotedPlayer(playerId).map(a -> a.getClub().getName()).orElse(null);
    }

    // ================================================================== ADMIN / GOVERNMENT / public

    public record AdminOverview(String season, List<AcademyQueries.ClubCounts> clubs, List<AcademyFraudWarning> fraud, int minTeams) {
    }

    /** Counts per club and age group, compliance, age-fraud warnings. No guardian data, no documents. */
    @Transactional(readOnly = true)
    public AdminOverview adminOverview(UserPrincipal u) {
        if (u == null || u.getRole() != Role.ADMIN) {
            throw new AccessDeniedException("League admin only");
        }
        String season = settings.currentSeason();
        return new AdminOverview(season, queries.clubCounts(season, today()), fraudRepository.findAllForAdmin(),
                settings.academyMinTeams());
    }

    @Transactional
    public void reviewFraud(UserPrincipal u, Integer warningId, String note, String ip) {
        if (u == null || u.getRole() != Role.ADMIN) {
            throw new AccessDeniedException("League admin only");
        }
        AcademyFraudWarning w = fraudRepository.findById(warningId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.academy.warningNotFound")));
        if (w.getReviewedAt() != null) {
            throw new BusinessRuleException(Msg.t("error.academy.alreadyReviewed"));
        }
        String n = note == null ? "" : note.trim();
        if (n.length() < 5 || n.length() > 255) {
            throw new BusinessRuleException(Msg.t("error.reasonRequired"));
        }
        w.setReviewedBy(userRepository.getReferenceById(u.getId()));
        w.setReviewedAt(LocalDateTime.now(clock));
        w.setReviewNote(n);
        fraudRepository.save(w);
        auditService.log(u.getId(), AuditAction.UPDATE, "academy_fraud_warnings", warningId, null,
                AuditJson.of("reviewed", true, "note", n), ip);
    }

    /** GOVERNMENT: counts only (no club-level fraud details). */
    public record GovernmentCounts(String season, List<AcademyQueries.ClubCounts> clubs, long totalPlayers, long totalTeams) {
    }

    @Transactional(readOnly = true)
    public GovernmentCounts governmentCounts(UserPrincipal u) {
        if (u == null || u.getRole() != Role.GOVERNMENT) {
            throw new AccessDeniedException("Government only");
        }
        String season = settings.currentSeason();
        List<AcademyQueries.ClubCounts> clubs = queries.clubCounts(season, today());
        long players = clubs.stream().mapToLong(c -> c.u13() + c.u15() + c.u17() + c.u20()).sum();
        long teams = clubs.stream().mapToLong(AcademyQueries.ClubCounts::teams).sum();
        return new GovernmentCounts(season, clubs, players, teams);
    }

    /** Public: number of academy teams this season and youth match results - never a youth player's name. */
    public record PublicResult(LocalDate date, AgeGroup ageGroup, String opponent, String score) {
    }

    public record PublicAcademy(long teams, List<PublicResult> results) {
    }

    @Transactional(readOnly = true)
    public PublicAcademy publicAcademy(Integer clubId) {
        long teams = teamRepository.countByClubIdAndSeason(clubId, settings.currentSeason());
        List<PublicResult> results = sessionRepository.findResultsOfClub(clubId).stream().limit(10)
                .map(s -> new PublicResult(s.getSessionDate(), s.getTeam().getAgeGroup(), s.getOpponent(), s.getScore())).toList();
        return new PublicAcademy(teams, results);
    }

    /** Licensing: academy teams of the club in the current season. */
    @Transactional(readOnly = true)
    public long teamsThisSeason(Integer clubId) {
        return teamRepository.countByClubIdAndSeason(clubId, settings.currentSeason());
    }

    // ================================================================== helpers

    private void deleteOnRollback(String key) {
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
    }

    private static boolean hasFile(MultipartFile f) {
        return f != null && !f.isEmpty();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
