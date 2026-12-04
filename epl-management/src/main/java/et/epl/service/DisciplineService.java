package et.epl.service;

import et.epl.dto.ManualBanForm;
import et.epl.entity.DisciplineRecord;
import et.epl.entity.Fixture;
import et.epl.entity.Player;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.CardType;
import et.epl.entity.enums.PlayerStatus;
import et.epl.repository.DisciplineRecordRepository;
import et.epl.repository.FixtureRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Suspensions: the 5th-yellow bans, the remaining ban of each player, the player's status (ACTIVE <-> SUSPENDED,
 * changed automatically after every result), manual extra bans and reductions by the admin (reason required),
 * and the data of admin/discipline. The rules themselves are in SuspensionCalculator.
 */
@Service
public class DisciplineService {

    public static final String REASON_DIRECT_RED = "Direct red card";
    public static final String REASON_SECOND_YELLOW = "Second yellow card";

    private final DisciplineRecordRepository recordRepository;
    private final FixtureRepository fixtureRepository;
    private final PlayerRepository playerRepository;
    private final UserRepository userRepository;
    private final SuspensionCalculator calculator;
    private final AuditService auditService;

    public DisciplineService(DisciplineRecordRepository recordRepository, FixtureRepository fixtureRepository,
                             PlayerRepository playerRepository, UserRepository userRepository,
                             SuspensionCalculator calculator, AuditService auditService) {
        this.recordRepository = recordRepository;
        this.fixtureRepository = fixtureRepository;
        this.playerRepository = playerRepository;
        this.userRepository = userRepository;
        this.calculator = calculator;
        this.auditService = auditService;
    }

    // ===================================================================== recalculation

    /**
     * After a result was saved or edited: the 5th-yellow bans of the players who had cards in the match (now or
     * before the edit), then the remaining ban and status of every player of both clubs.
     */
    @Transactional
    public void recalculateAfterResult(Fixture f, Set<Integer> cardPlayerIds, Integer userId, String ip) {
        for (Integer playerId : cardPlayerIds) {
            recalculateYellowBans(playerId, userId, ip);
        }
        recalculateClub(f.getHomeClub().getId(), userId, ip);
        recalculateClub(f.getAwayClub().getId(), userId, ip);
    }

    /** Every player of the club with a discipline record, and every SUSPENDED player of the club. */
    @Transactional
    public void recalculateClub(Integer clubId, Integer userId, String ip) {
        Set<Integer> ids = new LinkedHashSet<>(recordRepository.findPlayerIdsOfClub(clubId));
        playerRepository.findByClubIdAndStatus(clubId, PlayerStatus.SUSPENDED).forEach(p -> ids.add(p.getId()));
        for (Integer id : ids) {
            updateStatus(id, userId, ip);
        }
    }

    /** The 5th, 10th ... yellow card of a season gets the ban; the others 0 (after an edit the numbers can move). */
    @Transactional
    public void recalculateYellowBans(Integer playerId, Integer userId, String ip) {
        Map<String, List<DisciplineRecord>> bySeason = new LinkedHashMap<>();
        for (DisciplineRecord d : recordRepository.findAllOfPlayer(playerId)) {
            if (!Boolean.TRUE.equals(d.getManual()) && d.getCardType() == CardType.YELLOW) {
                bySeason.computeIfAbsent(d.getFixture().getSeason(), s -> new ArrayList<>()).add(d);
            }
        }
        for (List<DisciplineRecord> yellows : bySeason.values()) {
            yellows.sort(Comparator.comparing((DisciplineRecord d) -> d.getFixture().getMatchDate())
                    .thenComparing(d -> d.getFixture().getId())
                    .thenComparing(d -> d.getMinute() == null ? 0 : d.getMinute())
                    .thenComparing(DisciplineRecord::getId));
            for (int i = 0; i < yellows.size(); i++) {
                DisciplineRecord d = yellows.get(i);
                int ban = calculator.yellowBan(i + 1);
                int old = d.getSuspensionMatches() == null ? 0 : d.getSuspensionMatches();
                if (old != ban) {
                    d.setSuspensionMatches(ban);
                    d.setReason(ban > 0 ? ordinal(i + 1) + " yellow card of the season" : null);
                    recordRepository.save(d);
                    auditService.log(userId, AuditAction.UPDATE, "discipline_records", d.getId(),
                            AuditJson.of("suspensionMatches", old), AuditJson.of("suspensionMatches", ban,
                                    "seasonYellowNumber", i + 1), ip);
                }
            }
        }
    }

    /** Matches of the ban still to serve. */
    @Transactional(readOnly = true)
    public int remaining(Integer playerId) {
        Player p = playerRepository.findById(playerId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.discipline.playerNotFound")));
        return remaining(p);
    }

    private int remaining(Player p) {
        List<SuspensionCalculator.Ban> bans = new ArrayList<>();
        for (DisciplineRecord d : recordRepository.findAllOfPlayer(p.getId())) {
            int m = d.getSuspensionMatches() == null ? 0 : d.getSuspensionMatches();
            if (m != 0) {
                bans.add(new SuspensionCalculator.Ban(key(d.getFixture()), m));
            }
        }
        if (bans.isEmpty()) {
            return 0;
        }
        List<SuspensionCalculator.MatchKey> played = p.getClub() == null ? List.of()
                : fixtureRepository.findPlayedByClub(p.getClub().getId()).stream().map(DisciplineService::key).toList();
        return SuspensionCalculator.remaining(played, bans);
    }

    /** ACTIVE -> SUSPENDED when a ban is left, SUSPENDED -> ACTIVE when it is served. Other statuses stay. */
    private int updateStatus(Integer playerId, Integer userId, String ip) {
        Player p = playerRepository.findById(playerId).orElse(null);
        if (p == null) {
            return 0;
        }
        int left = remaining(p);
        PlayerStatus old = p.getStatus();
        PlayerStatus now = old;
        if (left > 0 && old == PlayerStatus.ACTIVE) {
            now = PlayerStatus.SUSPENDED;
        } else if (left == 0 && old == PlayerStatus.SUSPENDED) {
            now = PlayerStatus.ACTIVE;
        }
        if (now != old) {
            p.setStatus(now);
            playerRepository.save(p);
            auditService.log(userId, AuditAction.UPDATE, "players", p.getId(), AuditJson.of("status", old),
                    AuditJson.of("status", now, "matchesLeft", left, "reason", "suspension recalculated"), ip);
        }
        return left;
    }

    // ===================================================================== manual bans and reductions

    /** An extra ban (e.g. violent conduct): served in the club's next matches. */
    @Transactional
    public DisciplineRecord addManualBan(ManualBanForm form, Integer adminId, String ip) {
        Player p = player(form.getPlayerId());
        DisciplineRecord d = manualRecord(p, form.getMatches(), "Extra ban: " + form.getReason().trim(), adminId);
        auditService.log(adminId, AuditAction.CREATE, "discipline_records", d.getId(), null,
                AuditJson.of("player", name(p), "matches", form.getMatches(), "reason", d.getReason(), "manual", true), ip);
        updateStatus(p.getId(), adminId, ip);
        return d;
    }

    /** A reduction (e.g. appeal): at most the matches still to serve. */
    @Transactional
    public DisciplineRecord reduceBan(ManualBanForm form, Integer adminId, String ip) {
        Player p = player(form.getPlayerId());
        int left = remaining(p);
        if (left == 0) {
            throw new BusinessRuleException(Msg.t("error.discipline.hasNoBanToReduce", name(p)));
        }
        if (form.getMatches() > left) {
            throw new BusinessRuleException(Msg.t("error.discipline.hasOnlyMatchEsLeft", name(p), left));
        }
        DisciplineRecord d = manualRecord(p, -form.getMatches(), "Reduction: " + form.getReason().trim(), adminId);
        auditService.log(adminId, AuditAction.CREATE, "discipline_records", d.getId(), AuditJson.of("matchesLeft", left),
                AuditJson.of("player", name(p), "matches", -form.getMatches(), "reason", d.getReason(), "manual", true), ip);
        updateStatus(p.getId(), adminId, ip);
        return d;
    }

    /** Manual rows hang on the club's latest PLAYED match, so they count from the next match on. */
    private DisciplineRecord manualRecord(Player p, int matches, String reason, Integer adminId) {
        if (p.getClub() == null) {
            throw new BusinessRuleException(Msg.t("error.discipline.hasNoClub", name(p)));
        }
        List<Fixture> played = fixtureRepository.findPlayedByClub(p.getClub().getId());
        if (played.isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.discipline.hasNotPlayedAMatch", p.getClub().getName()));
        }
        DisciplineRecord d = new DisciplineRecord();
        d.setPlayer(p);
        d.setFixture(played.get(played.size() - 1));
        d.setCardType(null);
        d.setMinute(null);
        d.setSuspensionMatches(matches);
        d.setManual(Boolean.TRUE);
        d.setReason(reason.length() > 255 ? reason.substring(0, 255) : reason);
        d.setAddedBy(userRepository.getReferenceById(adminId));
        return recordRepository.save(d);
    }

    // ===================================================================== admin/discipline page

    public record SuspendedRow(Player player, int matchesLeft, String reason) {
    }

    public record YellowRow(Player player, long yellows, boolean oneMoreIsBan) {
    }

    @Transactional(readOnly = true)
    public List<SuspendedRow> suspended() {
        List<SuspendedRow> rows = new ArrayList<>();
        for (Integer id : recordRepository.findPlayerIdsWithBans()) {
            Player p = playerRepository.findById(id).orElse(null);
            if (p == null) {
                continue;
            }
            int left = remaining(p);
            if (left > 0) {
                String reason = recordRepository.findAllOfPlayer(id).stream()
                        .filter(d -> d.getSuspensionMatches() != null && d.getSuspensionMatches() > 0)
                        .reduce((a, b) -> b).map(d -> d.getReason() == null ? String.valueOf(d.getCardType()) : d.getReason())
                        .orElse("-");
                if (p.getClub() != null) {
                    p.getClub().getName();   // loaded for the page (the session closes after this method)
                }
                rows.add(new SuspendedRow(p, left, reason));
            }
        }
        rows.sort(Comparator.comparing((SuspendedRow r) -> r.player().getClub() == null ? "" : r.player().getClub().getName())
                .thenComparing(r -> r.player().getLastName()));
        return rows;
    }

    @Transactional(readOnly = true)
    public List<YellowRow> yellowCounts(String season) {
        List<YellowRow> rows = new ArrayList<>();
        for (Object[] r : recordRepository.countYellowsBySeason(season)) {
            Player p = playerRepository.findById((Integer) r[0]).orElse(null);
            if (p != null) {
                long count = ((Number) r[1]).longValue();
                if (p.getClub() != null) {
                    p.getClub().getName();
                }
                rows.add(new YellowRow(p, count, calculator.oneMoreYellowIsBan(count)));
            }
        }
        rows.sort(Comparator.comparingLong(YellowRow::yellows).reversed().thenComparing(r -> r.player().getLastName()));
        return rows;
    }

    @Transactional(readOnly = true)
    public List<DisciplineRecord> history(String season, Integer clubId, String kind) {
        String k = kind == null || kind.isBlank() ? null : kind.trim().toUpperCase();
        if (k != null && !List.of("YELLOW", "RED", "MANUAL").contains(k)) {
            k = null;
        }
        return recordRepository.search(season == null || season.isBlank() ? null : season, clubId, k);
    }

    private Player player(Integer id) {
        return playerRepository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.discipline.playerNotFound")));
    }

    static SuspensionCalculator.MatchKey key(Fixture f) {
        return new SuspensionCalculator.MatchKey(f.getMatchDate(), f.getId());
    }

    static String name(Player p) {
        return p.getFirstName() + " " + p.getLastName();
    }

    static String ordinal(int n) {
        int mod100 = n % 100;
        String suffix = mod100 >= 11 && mod100 <= 13 ? "th" : switch (n % 10) {
            case 1 -> "st";
            case 2 -> "nd";
            case 3 -> "rd";
            default -> "th";
        };
        return n + suffix;
    }
}
