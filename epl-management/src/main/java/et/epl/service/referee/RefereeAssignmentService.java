package et.epl.service.referee;

import et.epl.dto.RefereeAssignmentForm;
import et.epl.dto.StandingRow;
import et.epl.entity.Fixture;
import et.epl.entity.Referee;
import et.epl.entity.RefereeAssignment;
import et.epl.entity.enums.AssignmentRole;
import et.epl.entity.enums.AssignmentStatus;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.FixtureStatus;
import et.epl.entity.enums.RefereeGrade;
import et.epl.entity.enums.RefereeStatus;
import et.epl.repository.FixtureRepository;
import et.epl.repository.RefereeAssignmentRepository;
import et.epl.repository.RefereeConflictRepository;
import et.epl.repository.RefereeRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import et.epl.service.AuditJson;
import et.epl.service.AuditService;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.SettingsService;
import et.epl.service.StandingsService;
import et.epl.service.ViewDates;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.security.SecureRandom;

/**
 * Stage 16A: match officials.
 * <p>Eligibility of a referee for a fixture and role (every reason is shown to the admin):
 * <ol>
 *   <li>status ACTIVE</li>
 *   <li>no declared conflict of interest with the home or the away club</li>
 *   <li>not from the home city of either club (setting referee_home_city_rule, default on)</li>
 *   <li>not already officiating another match that day</li>
 *   <li>at least referee_rest_days full days (default 3) between this and any other of his matches</li>
 *   <li>MAIN of a match between two top-6 clubs (current table of the season): grade FIFA or NATIONAL_A</li>
 *   <li>MAIN: at most referee_max_same_club matches (default 2) with the same club per season</li>
 * </ol>
 * The suggestion picks, role by role, the eligible referee with the fewest matches this season (ties: random).
 * <p>SECRECY: the officials are visible only to the admin and the assigned referees until referee_publish_hours
 * (default 24) before kick-off; then to clubs and the public. A change never deletes a row: the old row becomes
 * REPLACED, so late changes can be checked (alert).
 */
@Service
public class RefereeAssignmentService {

    public static final List<AssignmentRole> ROLES = List.of(AssignmentRole.MAIN, AssignmentRole.ASSISTANT_1,
            AssignmentRole.ASSISTANT_2, AssignmentRole.FOURTH);
    static final int TOP = 6;

    private final RefereeRepository refereeRepository;
    private final RefereeConflictRepository conflictRepository;
    private final RefereeAssignmentRepository assignmentRepository;
    private final FixtureRepository fixtureRepository;
    private final UserRepository userRepository;
    private final StandingsService standingsService;
    private final SettingsService settings;
    private final AuditService auditService;
    private final Clock clock;
    private final Random random = new SecureRandom();

    public RefereeAssignmentService(RefereeRepository refereeRepository, RefereeConflictRepository conflictRepository,
                                    RefereeAssignmentRepository assignmentRepository, FixtureRepository fixtureRepository,
                                    UserRepository userRepository, StandingsService standingsService, SettingsService settings,
                                    AuditService auditService, Clock clock) {
        this.refereeRepository = refereeRepository;
        this.conflictRepository = conflictRepository;
        this.assignmentRepository = assignmentRepository;
        this.fixtureRepository = fixtureRepository;
        this.userRepository = userRepository;
        this.standingsService = standingsService;
        this.settings = settings;
        this.auditService = auditService;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ eligibility

    /**
     * One referee for one fixture: matches this season, why he cannot be MAIN and why he cannot be an assistant /
     * fourth official (empty lists = eligible).
     */
    public record Candidate(Referee referee, int seasonMatches, List<String> mainReasons, List<String> otherReasons) {

        public boolean eligibleFor(AssignmentRole role) {
            return (role == AssignmentRole.MAIN ? mainReasons : otherReasons).isEmpty();
        }
    }

    /** Every referee with his reasons, for this fixture. Assignments of the fixture itself are ignored (they get replaced). */
    @Transactional(readOnly = true)
    public List<Candidate> candidates(Integer fixtureId) {
        Fixture f = fixture(fixtureId);
        int rest = settings.refereeRestDays();
        int maxSameClub = settings.refereeMaxSameClub();
        boolean cityRule = settings.refereeHomeCityRule();
        int homeId = f.getHomeClub().getId();
        int awayId = f.getAwayClub().getId();

        Set<String> conflicts = new HashSet<>();
        conflictRepository.findAll().forEach(c -> conflicts.add(c.getReferee().getId() + ":" + c.getClub().getId()));

        Map<Integer, List<RefereeAssignment>> near = new HashMap<>();
        for (RefereeAssignment a : assignmentRepository.findActiveBetween(f.getMatchDate().minusDays(rest + 1L).truncatedTo(ChronoUnit.DAYS),
                f.getMatchDate().plusDays(rest + 2L).truncatedTo(ChronoUnit.DAYS))) {
            if (!a.getFixture().getId().equals(f.getId())) {
                near.computeIfAbsent(a.getReferee().getId(), k -> new ArrayList<>()).add(a);
            }
        }
        Map<Integer, Integer> seasonMatches = new HashMap<>();
        Map<String, Integer> mainWithClub = new HashMap<>();
        for (RefereeAssignment a : assignmentRepository.findActiveBySeason(f.getSeason())) {
            if (a.getFixture().getId().equals(f.getId()) || a.getFixture().getStatus() == FixtureStatus.POSTPONED) {
                continue;
            }
            int refId = a.getReferee().getId();
            seasonMatches.merge(refId, 1, Integer::sum);
            if (a.getRole() == AssignmentRole.MAIN) {
                mainWithClub.merge(refId + ":" + a.getFixture().getHomeClub().getId(), 1, Integer::sum);
                mainWithClub.merge(refId + ":" + a.getFixture().getAwayClub().getId(), 1, Integer::sum);
            }
        }
        boolean bigMatch = bigMatch(f);

        List<Candidate> list = new ArrayList<>();
        for (Referee r : refereeRepository.findAllWithUser()) {
            List<String> common = new ArrayList<>();
            if (r.getStatus() != RefereeStatus.ACTIVE) {
                common.add(Msg.t("referees.why.status", Msg.orElse("enum.RefereeStatus." + r.getStatus(), r.getStatus().name())));
            }
            for (var club : List.of(f.getHomeClub(), f.getAwayClub())) {
                if (conflicts.contains(r.getId() + ":" + club.getId())) {
                    common.add(Msg.t("referees.why.conflict", club.getName()));
                }
                if (cityRule && club.getCity() != null && club.getCity().trim().equalsIgnoreCase(r.getHomeCity().trim())) {
                    common.add(Msg.t("referees.why.homeCity", club.getName(), club.getCity()));
                }
            }
            for (RefereeAssignment other : near.getOrDefault(r.getId(), List.of())) {
                long days = Math.abs(ChronoUnit.DAYS.between(other.getFixture().getMatchDate().toLocalDate(),
                        f.getMatchDate().toLocalDate()));
                String match = other.getFixture().getHomeClub().getName() + " - " + other.getFixture().getAwayClub().getName();
                if (days == 0) {
                    common.add(Msg.t("referees.why.sameDay", match));
                } else if (days <= rest) {
                    common.add(Msg.t("referees.why.rest", match, ViewDates.date(other.getFixture().getMatchDate().toLocalDate()),
                            String.valueOf(rest)));
                }
            }
            List<String> main = new ArrayList<>(common);
            if (bigMatch && r.getGrade() != RefereeGrade.FIFA && r.getGrade() != RefereeGrade.NATIONAL_A) {
                main.add(Msg.t("referees.why.grade"));
            }
            for (var club : List.of(f.getHomeClub(), f.getAwayClub())) {
                int times = mainWithClub.getOrDefault(r.getId() + ":" + club.getId(), 0);
                if (times >= maxSameClub) {
                    main.add(Msg.t("referees.why.rotation", club.getName(), String.valueOf(times), String.valueOf(maxSameClub)));
                }
            }
            list.add(new Candidate(r, seasonMatches.getOrDefault(r.getId(), 0), List.copyOf(main), List.copyOf(common)));
        }
        return list;
    }

    /** Both clubs are in the top 6 of the current table of the fixture's season. */
    boolean bigMatch(Fixture f) {
        List<StandingRow> table = standingsService.table(f.getSeason());
        Set<Integer> top = new HashSet<>();
        for (int i = 0; i < Math.min(TOP, table.size()); i++) {
            top.add(table.get(i).clubId());
        }
        return top.contains(f.getHomeClub().getId()) && top.contains(f.getAwayClub().getId());
    }

    @Transactional(readOnly = true)
    public boolean isBigMatch(Integer fixtureId) {
        return bigMatch(fixture(fixtureId));
    }

    /**
     * Suggestion: role by role (MAIN first) the eligible referee with the fewest matches this season; equal counts are
     * decided at random. A role stays empty (null) if nobody is eligible. Never returns an ineligible referee.
     */
    @Transactional(readOnly = true)
    public Map<AssignmentRole, Integer> suggest(Integer fixtureId) {
        List<Candidate> all = new ArrayList<>(candidates(fixtureId));
        Collections.shuffle(all, random);
        all.sort(Comparator.comparingInt(Candidate::seasonMatches));   // stable: random order among equal counts
        Map<AssignmentRole, Integer> picked = new EnumMap<>(AssignmentRole.class);
        Set<Integer> used = new HashSet<>();
        for (AssignmentRole role : ROLES) {
            Integer choice = null;
            for (Candidate c : all) {
                if (c.eligibleFor(role) && !used.contains(c.referee().getId())) {
                    choice = c.referee().getId();
                    break;
                }
            }
            picked.put(role, choice);
            if (choice != null) {
                used.add(choice);
            }
        }
        return picked;
    }

    // ------------------------------------------------------------------ assign

    public record SaveResult(int changed, boolean published) {
    }

    /**
     * Saves the four officials. Unchanged roles stay as they are (also a CONFIRMED status); a changed role makes the old
     * row REPLACED and adds a new ASSIGNED row with the fee of the referee's grade and role. Every official is checked again.
     */
    @Transactional
    public SaveResult assign(UserPrincipal admin, Integer fixtureId, RefereeAssignmentForm form, String ip) {
        Fixture f = fixtureRepository.findByIdForUpdate(fixtureId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.matchResult.fixtureNotFound")));
        LocalDateTime now = LocalDateTime.now(clock);
        if (f.getStatus() != FixtureStatus.SCHEDULED || !f.getMatchDate().isAfter(now)) {
            throw new BusinessRuleException(Msg.t("error.referee.notAssignable"));
        }
        Map<AssignmentRole, Integer> wanted = new EnumMap<>(AssignmentRole.class);
        wanted.put(AssignmentRole.MAIN, form.getMain());
        wanted.put(AssignmentRole.ASSISTANT_1, form.getAssistant1());
        wanted.put(AssignmentRole.ASSISTANT_2, form.getAssistant2());
        wanted.put(AssignmentRole.FOURTH, form.getFourth());
        if (new HashSet<>(wanted.values()).size() != ROLES.size() || wanted.containsValue(null)) {
            throw new BusinessRuleException(Msg.t("error.referee.fourDifferent"));
        }
        Map<Integer, Candidate> byReferee = new HashMap<>();
        candidates(fixtureId).forEach(c -> byReferee.put(c.referee().getId(), c));
        for (var e : wanted.entrySet()) {
            Candidate c = byReferee.get(e.getValue());
            if (c == null) {
                throw new BusinessRuleException(Msg.t("error.referee.notFound"));
            }
            if (!c.eligibleFor(e.getKey())) {
                List<String> reasons = e.getKey() == AssignmentRole.MAIN ? c.mainReasons() : c.otherReasons();
                throw new BusinessRuleException(Msg.t("error.referee.notEligible", c.referee().getUser().getFullName(),
                        Msg.orElse("enum.AssignmentRole." + e.getKey(), e.getKey().name()), String.join("; ", reasons)));
            }
        }

        Map<AssignmentRole, RefereeAssignment> current = new EnumMap<>(AssignmentRole.class);
        assignmentRepository.findActiveByFixture(fixtureId).forEach(a -> current.put(a.getRole(), a));
        boolean publish = isPublic(f, now);
        // first free every role that changes (the UNIQUE active role allows one active row per role)
        List<AssignmentRole> changing = new ArrayList<>();
        for (AssignmentRole role : ROLES) {
            RefereeAssignment old = current.get(role);
            if (old == null || !old.getReferee().getId().equals(wanted.get(role))) {
                changing.add(role);
                if (old != null) {
                    old.setStatus(AssignmentStatus.REPLACED);
                    old.setRespondedAt(now);
                    assignmentRepository.save(old);
                    auditService.log(admin.getId(), AuditAction.UPDATE, "referee_assignments", old.getId(),
                            AuditJson.of("status", AssignmentStatus.ASSIGNED, "refereeId", old.getReferee().getId()),
                            AuditJson.of("status", AssignmentStatus.REPLACED), ip);
                }
            }
        }
        assignmentRepository.flush();
        for (AssignmentRole role : changing) {
            Referee r = byReferee.get(wanted.get(role)).referee();
            RefereeAssignment a = new RefereeAssignment();
            a.setFixture(f);
            a.setReferee(r);
            a.setRole(role);
            a.setStatus(AssignmentStatus.ASSIGNED);
            a.setFee(fee(r.getGrade(), role));
            a.setFeePaid(Boolean.FALSE);
            a.setAssignedBy(userRepository.getReferenceById(admin.getId()));
            a.setAssignedAt(now);
            a.setPublished(publish);
            assignmentRepository.save(a);
            auditService.log(admin.getId(), AuditAction.CREATE, "referee_assignments", a.getId(), null,
                    AuditJson.of("fixtureId", fixtureId, "role", role, "refereeId", r.getId(), "fee", a.getFee(),
                            "hoursBeforeKickOff", ChronoUnit.HOURS.between(now, f.getMatchDate())), ip);
        }
        return new SaveResult(changing.size(), publish);
    }

    /** Fee from the settings: grade x (main / assistant / fourth). */
    public BigDecimal fee(RefereeGrade grade, AssignmentRole role) {
        String r = switch (role) {
            case MAIN -> "main";
            case ASSISTANT_1, ASSISTANT_2 -> "assistant";
            case FOURTH -> "fourth";
        };
        return settings.refereeFee(grade.name().toLowerCase(), r);
    }

    // ------------------------------------------------------------------ referee responses

    @Transactional
    public void confirm(UserPrincipal referee, Integer assignmentId, String ip) {
        RefereeAssignment a = own(referee, assignmentId);
        if (a.getStatus() != AssignmentStatus.ASSIGNED) {
            throw new BusinessRuleException(Msg.t("error.referee.notOpen"));
        }
        a.setStatus(AssignmentStatus.CONFIRMED);
        a.setRespondedAt(LocalDateTime.now(clock));
        assignmentRepository.save(a);
        auditService.log(referee.getId(), AuditAction.APPROVE, "referee_assignments", a.getId(),
                AuditJson.of("status", AssignmentStatus.ASSIGNED), AuditJson.of("status", AssignmentStatus.CONFIRMED), ip);
    }

    /** Declining frees the role; the admin sees it on the assignments page and in the alerts. */
    @Transactional
    public void decline(UserPrincipal referee, Integer assignmentId, String reason, String ip) {
        RefereeAssignment a = own(referee, assignmentId);
        if (!a.isActive()) {
            throw new BusinessRuleException(Msg.t("error.referee.notOpen"));
        }
        AssignmentStatus before = a.getStatus();
        a.setStatus(AssignmentStatus.DECLINED);
        a.setDeclineReason(reason.trim());
        a.setRespondedAt(LocalDateTime.now(clock));
        assignmentRepository.save(a);
        auditService.log(referee.getId(), AuditAction.REJECT, "referee_assignments", a.getId(), AuditJson.of("status", before),
                AuditJson.of("status", AssignmentStatus.DECLINED, "reason", a.getDeclineReason()), ip);
    }

    /** An assignment of the logged-in referee for a match that has not started. */
    private RefereeAssignment own(UserPrincipal referee, Integer assignmentId) {
        RefereeAssignment a = assignmentRepository.findById(assignmentId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.referee.assignmentNotFound")));
        if (!a.getReferee().getUser().getId().equals(referee.getId())) {
            throw new AccessDeniedException("Not your assignment");
        }
        if (!a.getFixture().getMatchDate().isAfter(LocalDateTime.now(clock)) || a.getFixture().getStatus() != FixtureStatus.SCHEDULED) {
            throw new BusinessRuleException(Msg.t("error.referee.matchStarted"));
        }
        return a;
    }

    // ------------------------------------------------------------------ fees

    @Transactional(readOnly = true)
    public List<RefereeAssignment> unpaidFees() {
        return assignmentRepository.findUnpaidFees();
    }

    @Transactional
    public void markFeePaid(UserPrincipal admin, Integer assignmentId, String reference, String ip) {
        RefereeAssignment a = assignmentRepository.findById(assignmentId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.referee.assignmentNotFound")));
        if (!a.isActive() || a.getFixture().getStatus() != FixtureStatus.PLAYED) {
            throw new BusinessRuleException(Msg.t("error.referee.feeNotDue"));
        }
        if (Boolean.TRUE.equals(a.getFeePaid())) {
            throw new BusinessRuleException(Msg.t("error.referee.feeAlreadyPaid"));
        }
        a.setFeePaid(Boolean.TRUE);
        a.setFeeReference(reference.trim());
        a.setFeePaidAt(LocalDateTime.now(clock));
        assignmentRepository.save(a);
        auditService.log(admin.getId(), AuditAction.UPDATE, "referee_assignments", a.getId(), AuditJson.of("feePaid", false),
                AuditJson.of("feePaid", true, "fee", a.getFee(), "reference", a.getFeeReference()), ip);
    }

    // ------------------------------------------------------------------ secrecy / publication

    /** When the officials of this fixture become visible to clubs and the public. */
    public LocalDateTime publishTime(Fixture f) {
        return f.getMatchDate().minusHours(settings.refereePublishHours());
    }

    public boolean isPublic(Fixture f, LocalDateTime now) {
        return !now.isBefore(publishTime(f));
    }

    /** One official as clubs and the public see him (name and role only). */
    public record Official(AssignmentRole role, String name, String grade) {
    }

    /**
     * Officials of the given fixtures that are already public (others are left out). Map fixture id -> officials in
     * role order. For the public fixture page and the clubs.
     */
    @Transactional(readOnly = true)
    public Map<Integer, List<Official>> publicOfficials(List<Integer> fixtureIds) {
        if (fixtureIds.isEmpty()) {
            return Map.of();
        }
        LocalDateTime now = LocalDateTime.now(clock);
        Map<Integer, List<Official>> map = new LinkedHashMap<>();
        List<RefereeAssignment> rows = new ArrayList<>(assignmentRepository.findActiveByFixtures(fixtureIds));
        rows.sort(Comparator.comparing(RefereeAssignment::getRole));
        for (RefereeAssignment a : rows) {
            if (isPublic(a.getFixture(), now)) {
                map.computeIfAbsent(a.getFixture().getId(), k -> new ArrayList<>())
                        .add(new Official(a.getRole(), a.getReferee().getUser().getFullName(), a.getReferee().getGrade().name()));
            }
        }
        return map;
    }

    /** A club's upcoming match with its officials, or with the time they will be announced. */
    public record ClubMatch(Fixture fixture, boolean published, LocalDateTime publishAt, List<Official> officials) {
    }

    @Transactional(readOnly = true)
    public List<ClubMatch> clubMatches(Integer clubId) {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Fixture> fixtures = fixtureRepository.findClubFrom(clubId, now.minusHours(3)).stream()
                .filter(f -> f.getStatus() == FixtureStatus.SCHEDULED).limit(10).toList();
        Map<Integer, List<Official>> officials = publicOfficials(fixtures.stream().map(Fixture::getId).toList());
        List<ClubMatch> out = new ArrayList<>();
        for (Fixture f : fixtures) {
            boolean pub = isPublic(f, now);
            out.add(new ClubMatch(f, pub, publishTime(f), pub ? officials.getOrDefault(f.getId(), List.of()) : List.of()));
        }
        return out;
    }

    /** Publication job: marks the rows that became public (the visibility itself depends only on the time). */
    @Transactional
    public int publishDue() {
        LocalDateTime now = LocalDateTime.now(clock);
        int n = 0;
        for (RefereeAssignment a : assignmentRepository.findToPublish(now.plusHours(settings.refereePublishHours()))) {
            a.setPublished(Boolean.TRUE);
            assignmentRepository.save(a);
            auditService.log(null, AuditAction.UPDATE, "referee_assignments", a.getId(), AuditJson.of("published", false),
                    AuditJson.of("published", true), null);
            n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ admin views

    public record FixtureStaffing(Fixture fixture, Map<AssignmentRole, RefereeAssignment> active, boolean published,
                                  LocalDateTime publishAt) {

        public int filled() {
            return active.size();
        }
    }

    /** Scheduled fixtures from today on, with their active officials. */
    @Transactional(readOnly = true)
    public List<FixtureStaffing> upcoming(int limit) {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Fixture> fixtures = fixtureRepository.findScheduledFrom(now.truncatedTo(ChronoUnit.DAYS)).stream().limit(limit).toList();
        Map<Integer, Map<AssignmentRole, RefereeAssignment>> active = new HashMap<>();
        if (!fixtures.isEmpty()) {
            for (RefereeAssignment a : assignmentRepository.findActiveByFixtures(fixtures.stream().map(Fixture::getId).toList())) {
                active.computeIfAbsent(a.getFixture().getId(), k -> new EnumMap<>(AssignmentRole.class)).put(a.getRole(), a);
            }
        }
        List<FixtureStaffing> out = new ArrayList<>();
        for (Fixture f : fixtures) {
            out.add(new FixtureStaffing(f, active.getOrDefault(f.getId(), new EnumMap<>(AssignmentRole.class)), isPublic(f, now),
                    publishTime(f)));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<RefereeAssignment> openDeclines() {
        return assignmentRepository.findOpenDeclines(LocalDateTime.now(clock));
    }

    @Transactional(readOnly = true)
    public List<RefereeAssignment> history(Integer fixtureId) {
        return assignmentRepository.findByFixture(fixtureId);
    }

    @Transactional(readOnly = true)
    public Map<AssignmentRole, RefereeAssignment> active(Integer fixtureId) {
        Map<AssignmentRole, RefereeAssignment> map = new EnumMap<>(AssignmentRole.class);
        assignmentRepository.findActiveByFixture(fixtureId).forEach(a -> map.put(a.getRole(), a));
        return map;
    }

    @Transactional(readOnly = true)
    public Fixture fixture(Integer fixtureId) {
        return fixtureRepository.findFull(fixtureId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.matchResult.fixtureNotFound")));
    }

    @Transactional(readOnly = true)
    public List<Fixture> playedFixtures(String season) {
        return fixtureRepository.findPlayedInSeason(season);
    }

    public LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
