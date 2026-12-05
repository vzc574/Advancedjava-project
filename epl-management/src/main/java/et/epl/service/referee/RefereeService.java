package et.epl.service.referee;

import et.epl.dto.RefereeConflictForm;
import et.epl.dto.RefereeCreateForm;
import et.epl.dto.RefereeEditForm;
import et.epl.dto.RefereeRatingForm;
import et.epl.dto.RefereeSettingsForm;
import et.epl.entity.Club;
import et.epl.entity.Fixture;
import et.epl.entity.Referee;
import et.epl.entity.RefereeAssignment;
import et.epl.entity.RefereeConflict;
import et.epl.entity.RefereeRating;
import et.epl.entity.User;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.FixtureStatus;
import et.epl.entity.enums.RefereeStatus;
import et.epl.entity.enums.Role;
import et.epl.repository.ClubRepository;
import et.epl.repository.FixtureRepository;
import et.epl.repository.RefereeAssignmentRepository;
import et.epl.repository.RefereeConflictRepository;
import et.epl.repository.RefereeRatingRepository;
import et.epl.repository.RefereeRepository;
import et.epl.repository.UserRepository;
import et.epl.security.PasswordGenerator;
import et.epl.security.UserPrincipal;
import et.epl.service.AuditJson;
import et.epl.service.AuditService;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.SettingsService;
import et.epl.service.UserManagementService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stage 16A: referees (accounts, grade, status), conflicts of interest, ratings, rankings, referee settings and the
 * data of the referee portal. Assignments are in {@link RefereeAssignmentService}, reports in {@link MatchReportService}.
 */
@Service
public class RefereeService {

    private final RefereeRepository refereeRepository;
    private final RefereeConflictRepository conflictRepository;
    private final RefereeAssignmentRepository assignmentRepository;
    private final RefereeRatingRepository ratingRepository;
    private final UserRepository userRepository;
    private final ClubRepository clubRepository;
    private final FixtureRepository fixtureRepository;
    private final UserManagementService userManagementService;
    private final PasswordEncoder passwordEncoder;
    private final SettingsService settings;
    private final AuditService auditService;
    private final Clock clock;

    public RefereeService(RefereeRepository refereeRepository, RefereeConflictRepository conflictRepository,
                          RefereeAssignmentRepository assignmentRepository, RefereeRatingRepository ratingRepository,
                          UserRepository userRepository, ClubRepository clubRepository, FixtureRepository fixtureRepository,
                          UserManagementService userManagementService, PasswordEncoder passwordEncoder,
                          SettingsService settings, AuditService auditService, Clock clock) {
        this.refereeRepository = refereeRepository;
        this.conflictRepository = conflictRepository;
        this.assignmentRepository = assignmentRepository;
        this.ratingRepository = ratingRepository;
        this.userRepository = userRepository;
        this.clubRepository = clubRepository;
        this.fixtureRepository = fixtureRepository;
        this.userManagementService = userManagementService;
        this.passwordEncoder = passwordEncoder;
        this.settings = settings;
        this.auditService = auditService;
        this.clock = clock;
    }

    public record NewReferee(Integer refereeId, String username, String password) {
    }

    // ------------------------------------------------------------------ referees

    @Transactional(readOnly = true)
    public List<Referee> all() {
        return refereeRepository.findAllWithUser();
    }

    @Transactional(readOnly = true)
    public Referee get(Integer id) {
        return refereeRepository.findWithUser(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.referee.notFound")));
    }

    /** The referee record of a logged-in REFEREE user. */
    @Transactional(readOnly = true)
    public Referee ofUser(Integer userId) {
        return refereeRepository.findByUserId(userId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.referee.notFound")));
    }

    /** Creates the referee and his REFEREE account with a temporary password (must be changed at the first login). */
    @Transactional
    public NewReferee create(UserPrincipal admin, RefereeCreateForm form, String ip) {
        String username = form.getUsername().trim();
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new BusinessRuleException(Msg.t("error.userManagement.theUsernameIsAlreadyTaken", username));
        }
        String licence = form.getLicenceNo().trim().toUpperCase();
        if (refereeRepository.existsByLicenceNo(licence)) {
            throw new BusinessRuleException(Msg.t("error.referee.licenceUsed", licence));
        }
        String password = PasswordGenerator.generate();
        User u = new User();
        u.setUsername(username);
        u.setPasswordHash(passwordEncoder.encode(password));
        u.setFullName(form.getFullName().trim());
        u.setEmail(blankToNull(form.getEmail()));
        u.setPhone(blankToNull(form.getPhone()));
        u.setRole(Role.REFEREE);
        u.setActive(Boolean.TRUE);
        u.setMustChangePassword(Boolean.TRUE);
        userRepository.save(u);

        Referee r = new Referee();
        r.setUser(u);
        r.setLicenceNo(licence);
        r.setGrade(form.getGrade());
        r.setHomeCity(form.getHomeCity().trim());
        r.setStatus(RefereeStatus.ACTIVE);
        refereeRepository.save(r);

        auditService.log(admin.getId(), AuditAction.CREATE, "users", u.getId(), null,
                AuditJson.of("username", username, "role", Role.REFEREE, "mustChangePassword", true), ip);
        auditService.log(admin.getId(), AuditAction.CREATE, "referees", r.getId(), null,
                AuditJson.of("licenceNo", licence, "grade", r.getGrade(), "homeCity", r.getHomeCity()), ip);
        return new NewReferee(r.getId(), username, password);
    }

    /** Grade, home city, status. RETIRED deactivates the account; back from RETIRED activates it again. */
    @Transactional
    public void update(UserPrincipal admin, Integer refereeId, RefereeEditForm form, String ip) {
        Referee r = get(refereeId);
        String old = AuditJson.of("grade", r.getGrade(), "homeCity", r.getHomeCity(), "status", r.getStatus());
        RefereeStatus before = r.getStatus();
        r.setGrade(form.getGrade());
        r.setHomeCity(form.getHomeCity().trim());
        r.setStatus(form.getStatus());
        refereeRepository.save(r);
        auditService.log(admin.getId(), AuditAction.UPDATE, "referees", r.getId(), old,
                AuditJson.of("grade", r.getGrade(), "homeCity", r.getHomeCity(), "status", r.getStatus()), ip);
        boolean active = Boolean.TRUE.equals(r.getUser().getActive());
        if (form.getStatus() == RefereeStatus.RETIRED && active) {
            userManagementService.setActive(admin, r.getUser().getId(), false, ip);
        } else if (before == RefereeStatus.RETIRED && form.getStatus() != RefereeStatus.RETIRED && !active) {
            userManagementService.setActive(admin, r.getUser().getId(), true, ip);
        }
    }

    // ------------------------------------------------------------------ conflicts of interest

    @Transactional(readOnly = true)
    public List<RefereeConflict> conflicts() {
        return conflictRepository.findAllFull();
    }

    @Transactional(readOnly = true)
    public List<RefereeConflict> conflictsOf(Integer refereeId) {
        return conflictRepository.findByReferee(refereeId);
    }

    /** Admin adds a conflict for any referee. */
    @Transactional
    public void addConflict(UserPrincipal admin, RefereeConflictForm form, String ip) {
        if (form.getRefereeId() == null) {
            throw new BusinessRuleException(Msg.t("error.referee.notFound"));
        }
        saveConflict(get(form.getRefereeId()), form, admin.getId(), ip);
    }

    /** A referee declares his own conflict on the portal. */
    @Transactional
    public void declareConflict(UserPrincipal referee, RefereeConflictForm form, String ip) {
        saveConflict(ofUser(referee.getId()), form, referee.getId(), ip);
    }

    private void saveConflict(Referee r, RefereeConflictForm form, Integer userId, String ip) {
        Club club = clubRepository.findById(form.getClubId())
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.userManagement.clubNotFound")));
        if (conflictRepository.existsByRefereeIdAndClubId(r.getId(), club.getId())) {
            throw new BusinessRuleException(Msg.t("error.referee.conflictExists", club.getName()));
        }
        RefereeConflict c = new RefereeConflict();
        c.setReferee(r);
        c.setClub(club);
        c.setReason(form.getReason().trim());
        c.setDeclaredBy(userRepository.getReferenceById(userId));
        c.setDeclaredAt(LocalDateTime.now(clock));
        conflictRepository.save(c);
        auditService.log(userId, AuditAction.CREATE, "referee_conflicts", c.getId(), null,
                AuditJson.of("refereeId", r.getId(), "clubId", club.getId(), "reason", c.getReason()), ip);
    }

    /** Only the admin removes a conflict (e.g. declared by mistake). */
    @Transactional
    public void deleteConflict(UserPrincipal admin, Integer conflictId, String ip) {
        RefereeConflict c = conflictRepository.findById(conflictId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.referee.conflictNotFound")));
        String old = AuditJson.of("refereeId", c.getReferee().getId(), "clubId", c.getClub().getId(), "reason", c.getReason());
        conflictRepository.delete(c);
        auditService.log(admin.getId(), AuditAction.DELETE, "referee_conflicts", conflictId, old, null, ip);
    }

    // ------------------------------------------------------------------ ratings

    /** Rates one official of a PLAYED match, once (1.0 - 10.0). */
    @Transactional
    public void rate(UserPrincipal admin, Integer fixtureId, RefereeRatingForm form, String ip) {
        Fixture f = fixtureRepository.findById(fixtureId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.matchResult.fixtureNotFound")));
        if (f.getStatus() != FixtureStatus.PLAYED) {
            throw new BusinessRuleException(Msg.t("error.referee.rateNotPlayed"));
        }
        boolean officiated = assignmentRepository.findActiveByFixture(fixtureId).stream()
                .anyMatch(a -> a.getReferee().getId().equals(form.getRefereeId()));
        if (!officiated) {
            throw new BusinessRuleException(Msg.t("error.referee.rateNotOfficial"));
        }
        if (ratingRepository.existsByFixtureIdAndRefereeId(fixtureId, form.getRefereeId())) {
            throw new BusinessRuleException(Msg.t("error.referee.alreadyRated"));
        }
        BigDecimal score = form.getScore().setScale(1, RoundingMode.HALF_UP);
        if (score.compareTo(BigDecimal.ONE) < 0 || score.compareTo(BigDecimal.TEN) > 0) {
            throw new BusinessRuleException(Msg.t("validation.referee.score"));
        }
        RefereeRating r = new RefereeRating();
        r.setFixture(f);
        r.setReferee(refereeRepository.getReferenceById(form.getRefereeId()));
        r.setRatedBy(userRepository.getReferenceById(admin.getId()));
        r.setScore(score);
        r.setNotes(blankToNull(form.getNotes()));
        r.setRatedAt(LocalDateTime.now(clock));
        ratingRepository.save(r);
        auditService.log(admin.getId(), AuditAction.CREATE, "referee_ratings", r.getId(), null,
                AuditJson.of("fixtureId", fixtureId, "refereeId", form.getRefereeId(), "score", score), ip);
    }

    @Transactional(readOnly = true)
    public Map<Integer, RefereeRating> ratingsOf(Integer fixtureId) {
        Map<Integer, RefereeRating> map = new HashMap<>();
        ratingRepository.findByFixture(fixtureId).forEach(r -> map.put(r.getReferee().getId(), r));
        return map;
    }

    /** One line of the season ranking: matches = active assignments of PLAYED fixtures of the season. */
    public record RankRow(int position, Referee referee, int matches, long ratings, BigDecimal average) {
    }

    @Transactional(readOnly = true)
    public List<RankRow> ranking(String season) {
        Map<Integer, Referee> byId = new LinkedHashMap<>();
        refereeRepository.findAllWithUser().forEach(r -> byId.put(r.getId(), r));
        Map<Integer, Integer> matches = new HashMap<>();
        for (RefereeAssignment a : assignmentRepository.findActiveBySeason(season)) {
            if (a.getFixture().getStatus() == FixtureStatus.PLAYED) {
                matches.merge(a.getReferee().getId(), 1, Integer::sum);
            }
        }
        List<RankRow> rows = new ArrayList<>();
        int pos = 0;
        for (Object[] o : ratingRepository.ranking(season)) {
            Referee r = byId.get((Integer) o[0]);
            if (r != null) {
                rows.add(new RankRow(++pos, r, matches.getOrDefault(r.getId(), 0), (Long) o[1], average(o[2])));
            }
        }
        rows.sort(Comparator.comparing(RankRow::average).reversed().thenComparing(r -> r.referee().getUser().getFullName()));
        List<RankRow> numbered = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            RankRow r = rows.get(i);
            numbered.add(new RankRow(i + 1, r.referee(), r.matches(), r.ratings(), r.average()));
        }
        return numbered;
    }

    static BigDecimal average(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        return new BigDecimal(value.toString()).setScale(2, RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------------ portal

    /** A season's rating of the logged-in referee; average is null while hidden (season running, setting off). */
    public record SeasonRating(String season, long ratings, BigDecimal average, boolean visible) {
    }

    public record Portal(Referee referee, List<RefereeAssignment> upcoming, List<RefereeAssignment> past,
                         List<RefereeConflict> conflicts, List<SeasonRating> ratings, BigDecimal feesPaid, BigDecimal feesOpen,
                         LocalDateTime now) {
    }

    @Transactional(readOnly = true)
    public Portal portal(Integer userId) {
        Referee r = ofUser(userId);
        LocalDateTime now = LocalDateTime.now(clock);
        List<RefereeAssignment> upcoming = new ArrayList<>();
        List<RefereeAssignment> past = new ArrayList<>();
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal open = BigDecimal.ZERO;
        for (RefereeAssignment a : assignmentRepository.findByReferee(r.getId())) {
            boolean future = a.getFixture().getMatchDate().isAfter(now) && a.getFixture().getStatus() != FixtureStatus.PLAYED;
            if (future) {
                upcoming.add(0, a);   // nearest first
            } else if (a.isActive()) {
                past.add(a);
                if (a.getFixture().getStatus() == FixtureStatus.PLAYED) {
                    if (Boolean.TRUE.equals(a.getFeePaid())) {
                        paid = paid.add(a.getFee());
                    } else {
                        open = open.add(a.getFee());
                    }
                }
            }
        }
        List<SeasonRating> ratings = new ArrayList<>();
        for (Object[] o : ratingRepository.bySeasonOf(r.getId())) {
            String season = (String) o[0];
            boolean visible = seasonOver(season) || settings.refereeRatingsVisible();
            ratings.add(new SeasonRating(season, (Long) o[1], visible ? average(o[2]) : null, visible));
        }
        return new Portal(r, upcoming, past, conflictRepository.findByReferee(r.getId()), ratings, paid, open, now);
    }

    /** A season is over when it is older than the current season, or the current season has ended. */
    boolean seasonOver(String season) {
        String current = settings.currentSeason();
        if (season.compareTo(current) < 0) {
            return true;
        }
        return season.equals(current) && LocalDate.now(clock).isAfter(settings.seasonEnd());
    }

    // ------------------------------------------------------------------ settings

    @Transactional(readOnly = true)
    public RefereeSettingsForm settingsForm() {
        RefereeSettingsForm f = new RefereeSettingsForm();
        f.setHomeCityRule(settings.refereeHomeCityRule());
        f.setRestDays(settings.refereeRestDays());
        f.setMaxSameClub(settings.refereeMaxSameClub());
        f.setPublishHours(settings.refereePublishHours());
        f.setRatingsVisible(settings.refereeRatingsVisible());
        Map<String, String> all = settings.all();
        for (String key : SettingsService.REFEREE_FEE_KEYS) {
            f.getFees().put(key, all.get(key));
        }
        return f;
    }

    @Transactional
    public void saveSettings(UserPrincipal admin, RefereeSettingsForm form, String ip) {
        Map<String, String> v = new LinkedHashMap<>();
        v.put(SettingsService.REFEREE_HOME_CITY_RULE, String.valueOf(form.isHomeCityRule()));
        v.put(SettingsService.REFEREE_REST_DAYS, String.valueOf(form.getRestDays()));
        v.put(SettingsService.REFEREE_MAX_SAME_CLUB, String.valueOf(form.getMaxSameClub()));
        v.put(SettingsService.REFEREE_PUBLISH_HOURS, String.valueOf(form.getPublishHours()));
        v.put(SettingsService.REFEREE_RATINGS_VISIBLE, String.valueOf(form.isRatingsVisible()));
        for (String key : SettingsService.REFEREE_FEE_KEYS) {
            String value = form.getFees().get(key);
            if (value == null || value.isBlank()) {
                throw new BusinessRuleException(Msg.t("error.settings.refereeFee"));
            }
            v.put(key, value.trim());
        }
        settings.save(v, admin.getId(), ip);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
