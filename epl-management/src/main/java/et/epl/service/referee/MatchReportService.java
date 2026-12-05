package et.epl.service.referee;

import et.epl.dto.MatchReportForm;
import et.epl.entity.Fixture;
import et.epl.entity.MatchReport;
import et.epl.entity.MatchReportCard;
import et.epl.entity.Player;
import et.epl.entity.Referee;
import et.epl.entity.RefereeAssignment;
import et.epl.entity.enums.AssignmentRole;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.CardType;
import et.epl.entity.enums.FixtureStatus;
import et.epl.entity.enums.MatchReportStatus;
import et.epl.entity.enums.PlayerStatus;
import et.epl.repository.FixtureRepository;
import et.epl.repository.MatchReportRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.RefereeAssignmentRepository;
import et.epl.repository.RefereeQueries;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import et.epl.service.AuditJson;
import et.epl.service.AuditService;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Stage 16A: the MAIN referee's match report.
 * Rules: only the active MAIN referee of the fixture; after kick-off and at most {@link #HOURS} hours later; one report
 * per match; cards only for players of the two clubs (max two yellows and one red per player).
 * The admin's match sheet shows the report next to it and every difference (score, cards per player); the admin verifies it.
 */
@Service
public class MatchReportService {

    public static final int HOURS = 48;

    private final MatchReportRepository reportRepository;
    private final RefereeAssignmentRepository assignmentRepository;
    private final FixtureRepository fixtureRepository;
    private final PlayerRepository playerRepository;
    private final UserRepository userRepository;
    private final RefereeService refereeService;
    private final AuditService auditService;
    private final RefereeQueries refereeQueries;
    private final Clock clock;

    public MatchReportService(MatchReportRepository reportRepository, RefereeAssignmentRepository assignmentRepository,
                              FixtureRepository fixtureRepository, PlayerRepository playerRepository,
                              UserRepository userRepository, RefereeService refereeService, AuditService auditService,
                              RefereeQueries refereeQueries, Clock clock) {
        this.reportRepository = reportRepository;
        this.assignmentRepository = assignmentRepository;
        this.fixtureRepository = fixtureRepository;
        this.playerRepository = playerRepository;
        this.userRepository = userRepository;
        this.refereeService = refereeService;
        this.auditService = auditService;
        this.refereeQueries = refereeQueries;
        this.clock = clock;
    }

    /** The report page: fixture, players of both clubs, the deadline. */
    public record ReportPage(Fixture fixture, Referee referee, List<Player> homePlayers, List<Player> awayPlayers,
                             LocalDateTime deadline) {
    }

    @Transactional(readOnly = true)
    public ReportPage page(UserPrincipal user, Integer fixtureId) {
        Referee r = refereeService.ofUser(user.getId());
        Fixture f = checkMayReport(r, fixtureId);
        return new ReportPage(f, r, squad(f.getHomeClub().getId()), squad(f.getAwayClub().getId()), deadline(f));
    }

    private List<Player> squad(Integer clubId) {
        return playerRepository.findByClubIdAndStatusInOrderByLastNameAscFirstNameAsc(clubId,
                EnumSet.of(PlayerStatus.ACTIVE, PlayerStatus.INJURED, PlayerStatus.SUSPENDED));
    }

    public LocalDateTime deadline(Fixture f) {
        return f.getMatchDate().plusHours(HOURS);
    }

    /** Throws if this referee may not report this fixture now; returns the fixture. */
    Fixture checkMayReport(Referee r, Integer fixtureId) {
        Fixture f = fixtureRepository.findFull(fixtureId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.matchResult.fixtureNotFound")));
        boolean main = assignmentRepository.findActiveByFixture(fixtureId).stream()
                .anyMatch(a -> a.getRole() == AssignmentRole.MAIN && a.getReferee().getId().equals(r.getId()));
        if (!main) {
            throw new BusinessRuleException(Msg.t("error.report.notMain"));
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (f.getStatus() == FixtureStatus.POSTPONED || now.isBefore(f.getMatchDate())) {
            throw new BusinessRuleException(Msg.t("error.report.notYet"));
        }
        if (now.isAfter(deadline(f))) {
            throw new BusinessRuleException(Msg.t("error.report.tooLate", String.valueOf(HOURS)));
        }
        if (reportRepository.existsByFixtureId(fixtureId)) {
            throw new BusinessRuleException(Msg.t("error.report.exists"));
        }
        return f;
    }

    @Transactional
    public MatchReport submit(UserPrincipal user, Integer fixtureId, MatchReportForm form, String ip) {
        Referee r = refereeService.ofUser(user.getId());
        Fixture f = checkMayReport(r, fixtureId);
        int homeId = f.getHomeClub().getId();
        int awayId = f.getAwayClub().getId();

        List<MatchReportForm.CardRow> rows = form.getCards().stream().filter(c -> !c.isEmpty())
                .sorted(Comparator.comparing(c -> c.getMinute() == null ? 0 : c.getMinute())).toList();
        Map<Integer, int[]> perPlayer = new LinkedHashMap<>();
        List<MatchReportCard> cards = new ArrayList<>();
        for (MatchReportForm.CardRow row : rows) {
            if (row.getMinute() == null || row.getType() == null) {
                throw new BusinessRuleException(Msg.t("error.report.cardIncomplete"));
            }
            Player p = playerRepository.findById(row.getPlayerId())
                    .orElseThrow(() -> new BusinessRuleException(Msg.t("error.userManagement.playerNotFound")));
            if (p.getClub() == null || (p.getClub().getId() != homeId && p.getClub().getId() != awayId)) {
                throw new BusinessRuleException(Msg.t("error.report.playerNotInMatch", p.getFirstName() + " " + p.getLastName()));
            }
            int[] count = perPlayer.computeIfAbsent(p.getId(), k -> new int[2]);
            if (count[1] > 0) {
                throw new BusinessRuleException(Msg.t("error.report.afterRed", p.getFirstName() + " " + p.getLastName()));
            }
            if (row.getType() == CardType.YELLOW) {
                count[0]++;
                if (count[0] > 2) {
                    throw new BusinessRuleException(Msg.t("error.report.threeYellows", p.getFirstName() + " " + p.getLastName()));
                }
                if (count[0] == 2) {
                    count[1]++;   // second yellow: sent off
                }
            } else {
                count[1]++;
            }
            MatchReportCard c = new MatchReportCard();
            c.setPlayer(p);
            c.setMinute(row.getMinute());
            c.setCardType(row.getType());
            c.setReason(row.getReason() == null || row.getReason().isBlank() ? null : row.getReason().trim());
            cards.add(c);
        }

        MatchReport m = new MatchReport();
        m.setFixture(f);
        m.setReferee(r);
        m.setSubmittedAt(LocalDateTime.now(clock));
        m.setHomeScore(form.getHomeScore());
        m.setAwayScore(form.getAwayScore());
        m.setIncidents(blankToNull(form.getIncidents()));
        m.setCrowdIssues(blankToNull(form.getCrowdIssues()));
        m.setStatus(MatchReportStatus.SUBMITTED);
        for (MatchReportCard c : cards) {
            c.setReport(m);
            m.getCards().add(c);
        }
        reportRepository.save(m);
        auditService.log(user.getId(), AuditAction.CREATE, "match_reports", m.getId(), null,
                AuditJson.of("fixtureId", fixtureId, "score", m.getHomeScore() + "-" + m.getAwayScore(), "cards", cards.size(),
                        "incidents", m.getIncidents() != null, "crowdIssues", m.getCrowdIssues() != null), ip);
        return m;
    }

    // ------------------------------------------------------------------ comparison with the match sheet

    /** One difference: SCORE (sheet "2-1", report "1-1") or CARDS of a player (yellow / red counts). */
    public record Difference(String kind, String player, String sheet, String report) {
    }

    /**
     * Differences between the admin's match sheet and the referee's report. Cards are compared per player as counts of
     * yellows and reds; a second yellow (saved as RED "Second yellow card" on the sheet) counts as a yellow on both sides.
     */
    public static List<Difference> differences(int sheetHome, int sheetAway, int reportHome, int reportAway,
                                               List<RefereeQueries.Card> sheet, List<RefereeQueries.Card> report) {
        List<Difference> out = new ArrayList<>();
        if (sheetHome != reportHome || sheetAway != reportAway) {
            out.add(new Difference("SCORE", null, sheetHome + "-" + sheetAway, reportHome + "-" + reportAway));
        }
        Map<Integer, String> names = new LinkedHashMap<>();
        Map<Integer, int[]> counts = new LinkedHashMap<>();   // [sheet yellow, sheet red, report yellow, report red]
        for (RefereeQueries.Card c : sheet) {
            names.put(c.playerId(), c.playerName());
            counts.computeIfAbsent(c.playerId(), k -> new int[4])["RED".equals(c.type()) ? 1 : 0]++;
        }
        for (RefereeQueries.Card c : report) {
            names.put(c.playerId(), c.playerName());
            counts.computeIfAbsent(c.playerId(), k -> new int[4])["RED".equals(c.type()) ? 3 : 2]++;
        }
        for (var e : counts.entrySet()) {
            int[] n = e.getValue();
            if (n[0] != n[2] || n[1] != n[3]) {
                out.add(new Difference("CARDS", names.get(e.getKey()), n[0] + "Y " + n[1] + "R", n[2] + "Y " + n[3] + "R"));
            }
        }
        return out;
    }

    /** The report of a fixture for the admin's match sheet, with the differences (empty if the sheet is not saved yet). */
    public record SheetComparison(MatchReport report, List<Difference> differences, boolean sheetSaved) {
    }

    @Transactional(readOnly = true)
    public Optional<SheetComparison> forSheet(Integer fixtureId) {
        Optional<MatchReport> found = reportRepository.findFull(fixtureId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        MatchReport m = found.get();
        Fixture f = fixtureRepository.findById(fixtureId).orElseThrow();
        boolean saved = f.getStatus() == FixtureStatus.PLAYED && f.getHomeScore() != null;
        if (!saved) {
            return Optional.of(new SheetComparison(m, List.of(), false));
        }
        List<RefereeQueries.Card> report = m.getCards().stream()
                .map(c -> new RefereeQueries.Card(c.getPlayer().getId(), c.getPlayer().getFirstName() + " " + c.getPlayer().getLastName(),
                        c.getCardType().name())).toList();
        return Optional.of(new SheetComparison(m, differences(f.getHomeScore(), f.getAwayScore(), m.getHomeScore(),
                m.getAwayScore(), refereeQueries.sheetCards(fixtureId), report), true));
    }

    /** The admin verifies the report (after the result was entered). */
    @Transactional
    public void verify(UserPrincipal admin, Integer fixtureId, String ip) {
        MatchReport m = reportRepository.findFull(fixtureId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.report.notFound")));
        if (m.getStatus() == MatchReportStatus.VERIFIED) {
            throw new BusinessRuleException(Msg.t("error.report.alreadyVerified"));
        }
        if (m.getFixture().getStatus() != FixtureStatus.PLAYED) {
            throw new BusinessRuleException(Msg.t("error.report.sheetFirst"));
        }
        m.setStatus(MatchReportStatus.VERIFIED);
        m.setVerifiedBy(userRepository.getReferenceById(admin.getId()));
        m.setVerifiedAt(LocalDateTime.now(clock));
        reportRepository.save(m);
        auditService.log(admin.getId(), AuditAction.APPROVE, "match_reports", m.getId(),
                AuditJson.of("status", MatchReportStatus.SUBMITTED), AuditJson.of("status", MatchReportStatus.VERIFIED), ip);
    }

    /** Is there a report of this fixture already (portal: report link or "submitted")? */
    @Transactional(readOnly = true)
    public boolean exists(Integer fixtureId) {
        return reportRepository.existsByFixtureId(fixtureId);
    }

    /** Fixtures where the referee (MAIN) may still write his report now. */
    @Transactional(readOnly = true)
    public List<Integer> reportable(Referee r, List<RefereeAssignment> past) {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Integer> ids = new ArrayList<>();
        for (RefereeAssignment a : past) {
            Fixture f = a.getFixture();
            if (a.getRole() == AssignmentRole.MAIN && a.isActive() && f.getStatus() != FixtureStatus.POSTPONED
                    && !now.isBefore(f.getMatchDate()) && !now.isAfter(deadline(f)) && !reportRepository.existsByFixtureId(f.getId())) {
                ids.add(f.getId());
            }
        }
        return ids;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
