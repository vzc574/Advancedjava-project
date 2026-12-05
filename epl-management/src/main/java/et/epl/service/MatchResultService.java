package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.dto.MatchSheetForm;
import et.epl.dto.RatingAdjustForm;
import et.epl.entity.Club;
import et.epl.entity.DisciplineRecord;
import et.epl.entity.Fixture;
import et.epl.entity.MatchGoal;
import et.epl.entity.Player;
import et.epl.entity.PlayerMatchStat;
import et.epl.entity.User;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.CardType;
import et.epl.entity.enums.FixtureStatus;
import et.epl.entity.enums.GoalType;
import et.epl.entity.enums.PlayerStatus;
import et.epl.entity.enums.Position;
import et.epl.repository.DisciplineRecordRepository;
import et.epl.repository.FixtureRepository;
import et.epl.repository.MatchGoalRepository;
import et.epl.repository.PlayerMatchStatRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * admin/match-sheet/{fixtureId}: validates and saves a match result in ONE transaction.
 * <pre>
 *  1. fixture -> PLAYED, scores, attendance, result_entered_by / _at (and result_edit_reason on an edit)
 *  2. match_goals (an OWN_GOAL counts for the OTHER club: match_goals.club_id = the club that gets the goal)
 *  3. player_match_stats: goals, assists, cards, clean sheet, calculated_rating (RatingCalculator, win/draw/loss)
 *  4. discipline_records for every card (a second yellow is saved as a RED "Second yellow card") + suspensions
 *  5. player statuses (SUSPENDED / ACTIVE) recalculated by DisciplineService
 *  6. public caches (standings, top scorers, transparency) evicted; everything audited
 * </pre>
 * Editing (ADMIN, reason required, within app.match.edit-days of the entry) deletes and re-creates the goals, stats
 * and card records of that fixture in the same way; the admin's adjusted ratings of players still on the sheet are kept.
 */
@Service
public class MatchResultService {

    public static final int STARTERS = 11;
    private static final Set<PlayerStatus> SQUAD = EnumSet.of(PlayerStatus.ACTIVE, PlayerStatus.INJURED, PlayerStatus.SUSPENDED);

    private final FixtureRepository fixtureRepository;
    private final PlayerRepository playerRepository;
    private final MatchGoalRepository goalRepository;
    private final PlayerMatchStatRepository statRepository;
    private final DisciplineRecordRepository disciplineRepository;
    private final UserRepository userRepository;
    private final RatingCalculator ratingCalculator;
    private final SuspensionCalculator suspensionCalculator;
    private final DisciplineService disciplineService;
    private final PublicCacheService publicCache;
    private final AuditService auditService;
    private final AppProperties app;
    private final Clock clock;

    /** Stage 16B: the pre-season checkup rule (optional so the plain unit tests can build this service without it). */
    private et.epl.service.medical.MedicalService medicalService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setMedicalService(et.epl.service.medical.MedicalService medicalService) {
        this.medicalService = medicalService;
    }

    public MatchResultService(FixtureRepository fixtureRepository, PlayerRepository playerRepository,
                              MatchGoalRepository goalRepository, PlayerMatchStatRepository statRepository,
                              DisciplineRecordRepository disciplineRepository, UserRepository userRepository,
                              RatingCalculator ratingCalculator, SuspensionCalculator suspensionCalculator,
                              DisciplineService disciplineService, PublicCacheService publicCache,
                              AuditService auditService, AppProperties app, Clock clock) {
        this.fixtureRepository = fixtureRepository;
        this.playerRepository = playerRepository;
        this.goalRepository = goalRepository;
        this.statRepository = statRepository;
        this.disciplineRepository = disciplineRepository;
        this.userRepository = userRepository;
        this.ratingCalculator = ratingCalculator;
        this.suspensionCalculator = suspensionCalculator;
        this.disciplineService = disciplineService;
        this.publicCache = publicCache;
        this.auditService = auditService;
        this.app = app;
        this.clock = clock;
    }

    /** All rule violations of a match sheet at once, so the admin can fix them together. */
    public static class MatchSheetException extends BusinessRuleException {
        private final List<String> errors;

        public MatchSheetException(List<String> errors) {
            super(errors.size() == 1 ? errors.get(0) : "The match sheet has " + errors.size() + " errors.");
            this.errors = List.copyOf(errors);
        }

        public List<String> getErrors() {
            return errors;
        }
    }

    // ===================================================================== pure validation + calculation

    public record SquadPlayer(int id, String name, int clubId, Position position, PlayerStatus status) {
    }

    public record LineupEntry(int clubId, int playerId, boolean starter, int minutes, int shotsOnTarget, int saves) {
    }

    public record GoalEntry(int minute, int scorerId, Integer assistId, GoalType type) {
    }

    public record CardEntry(int playerId, int minute, CardType type) {
    }

    /**
     * Everything the rules need. squad: players of both clubs by id. allowedSuspended: players already on this
     * match's saved sheet (an edit may keep a player who is suspended now because of a card in this match).
     */
    public record SheetInput(int homeClubId, String homeName, int awayClubId, String awayName, int homeScore, int awayScore,
                             Map<Integer, SquadPlayer> squad, Set<Integer> allowedSuspended,
                             List<LineupEntry> lineup, List<GoalEntry> goals, List<CardEntry> cards) {
    }

    /** forClubId: the club that gets the goal (the other club for an own goal). */
    public record GoalEvent(int minute, int scorerId, Integer assistId, GoalType type, int forClubId) {
    }

    /** A card as it is saved: a second yellow is a RED with secondYellow = true. */
    public record CardEvent(int playerId, int minute, CardType type, boolean secondYellow) {
    }

    public record PlayerLine(SquadPlayer player, boolean started, int minutes, int goals, int assists, int shotsOnTarget,
                             int saves, int ownGoals, int yellowCards, boolean redCard, boolean cleanSheet, BigDecimal rating) {
    }

    public record Computed(List<PlayerLine> lines, List<GoalEvent> goals, List<CardEvent> cards) {
    }

    /** Checks every rule; throws MatchSheetException with all errors, or returns the stats to save. */
    public Computed validate(SheetInput in) {
        List<String> errors = new ArrayList<>();
        int maxSubs = app.match().maxSubstitutes();
        int maxMinute = app.match().maxMinute();

        // ---- line-ups
        Map<Integer, LineupEntry> onSheet = new LinkedHashMap<>();
        for (int side = 0; side < 2; side++) {
            int clubId = side == 0 ? in.homeClubId() : in.awayClubId();
            String club = side == 0 ? in.homeName() : in.awayName();
            int starters = 0;
            int subs = 0;
            for (LineupEntry e : in.lineup()) {
                if (e.clubId() != clubId) {
                    continue;
                }
                SquadPlayer p = in.squad().get(e.playerId());
                if (p == null || p.clubId() != clubId) {
                    errors.add("Player #" + e.playerId() + " is not in the squad of " + club + ".");
                    continue;
                }
                if (onSheet.putIfAbsent(e.playerId(), e) != null) {
                    errors.add(p.name() + " is on the match sheet twice.");
                    continue;
                }
                if (p.status() == PlayerStatus.SUSPENDED && !in.allowedSuspended().contains(p.id())) {
                    errors.add(p.name() + " is SUSPENDED and cannot be on the match sheet.");
                }
                if (e.minutes() < 0 || e.minutes() > 120) {
                    errors.add(p.name() + ": minutes played must be 0 to 120.");
                }
                if (e.starter() && e.minutes() < 1) {
                    errors.add(p.name() + " started the match, so minutes played must be at least 1.");
                }
                if (e.saves() > 0 && p.position() != Position.GK) {
                    errors.add(p.name() + ": only goalkeepers have saves.");
                }
                if (e.shotsOnTarget() < 0 || e.saves() < 0) {
                    errors.add(p.name() + ": shots and saves cannot be negative.");
                }
                if (e.starter()) {
                    starters++;
                } else {
                    subs++;
                }
            }
            if (starters != STARTERS) {
                errors.add(club + ": exactly " + STARTERS + " starters are needed (" + starters + " chosen).");
            }
            if (subs > maxSubs) {
                errors.add(club + ": at most " + maxSubs + " substitutes (" + subs + " chosen).");
            }
        }

        // ---- cards (in minute order): max 2 yellows, second yellow = red, nothing after a red
        Map<Integer, Integer> yellowCount = new HashMap<>();
        for (CardEntry c : in.cards()) {
            if (c.type() == CardType.YELLOW) {
                yellowCount.merge(c.playerId(), 1, Integer::sum);
            }
        }
        yellowCount.forEach((id, n) -> {
            if (n > 2) {
                errors.add(playerName(in, id) + " has " + n + " yellow cards; at most 2 (the second one is a red card).");
            }
        });
        List<CardEntry> cards = new ArrayList<>(in.cards());
        cards.sort(Comparator.comparingInt(CardEntry::minute));
        Map<Integer, Integer> yellowsSoFar = new HashMap<>();
        Map<Integer, Integer> sentOffAt = new HashMap<>();
        List<CardEvent> cardEvents = new ArrayList<>();
        for (CardEntry c : cards) {
            String who = playerName(in, c.playerId());
            if (!onSheet.containsKey(c.playerId())) {
                errors.add("Card: " + who + " is not on the match sheet.");
                continue;
            }
            if (c.minute() < 1 || c.minute() > maxMinute) {
                errors.add("Card of " + who + ": minute must be 1 to " + maxMinute + ".");
                continue;
            }
            Integer off = sentOffAt.get(c.playerId());
            if (off != null) {
                if (yellowCount.getOrDefault(c.playerId(), 0) <= 2) {
                    errors.add(who + " was already sent off at minute " + off + "; no card after that (minute " + c.minute() + ").");
                }
                continue;
            }
            if (c.type() == CardType.YELLOW) {
                int n = yellowsSoFar.merge(c.playerId(), 1, Integer::sum);
                if (n == 2) {
                    cardEvents.add(new CardEvent(c.playerId(), c.minute(), CardType.RED, true));
                    sentOffAt.put(c.playerId(), c.minute());
                } else {
                    cardEvents.add(new CardEvent(c.playerId(), c.minute(), CardType.YELLOW, false));
                }
            } else {
                cardEvents.add(new CardEvent(c.playerId(), c.minute(), CardType.RED, false));
                sentOffAt.put(c.playerId(), c.minute());
            }
        }

        // ---- goals
        int homeGoals = 0;
        int awayGoals = 0;
        List<GoalEvent> goalEvents = new ArrayList<>();
        for (GoalEntry g : in.goals()) {
            String scorer = playerName(in, g.scorerId());
            LineupEntry s = onSheet.get(g.scorerId());
            if (s == null || s.minutes() < 1) {
                errors.add("Goal at minute " + g.minute() + ": " + scorer + " is not on the match sheet with minutes played.");
                continue;
            }
            if (g.minute() < 1 || g.minute() > maxMinute) {
                errors.add("Goal of " + scorer + ": minute must be 1 to " + maxMinute + ".");
                continue;
            }
            Integer off = sentOffAt.get(g.scorerId());
            if (off != null && g.minute() > off) {
                errors.add(scorer + " cannot score at minute " + g.minute() + " after the red card at minute " + off + ".");
            }
            if (g.assistId() != null) {
                String assist = playerName(in, g.assistId());
                LineupEntry a = onSheet.get(g.assistId());
                if (g.type() == GoalType.OWN_GOAL) {
                    errors.add("Own goal of " + scorer + " at minute " + g.minute() + ": an own goal has no assist.");
                } else if (g.assistId() == g.scorerId()) {
                    errors.add("Goal at minute " + g.minute() + ": scorer and assist must be different players.");
                } else if (a == null || a.minutes() < 1) {
                    errors.add("Goal at minute " + g.minute() + ": assist " + assist + " is not on the match sheet with minutes played.");
                } else if (a.clubId() != s.clubId()) {
                    errors.add("Goal at minute " + g.minute() + ": the assist must come from the scorer's club.");
                } else {
                    Integer assistOff = sentOffAt.get(g.assistId());
                    if (assistOff != null && g.minute() > assistOff) {
                        errors.add(assist + " cannot assist at minute " + g.minute() + " after the red card at minute " + assistOff + ".");
                    }
                }
            }
            int forClub = g.type() == GoalType.OWN_GOAL
                    ? (s.clubId() == in.homeClubId() ? in.awayClubId() : in.homeClubId())
                    : s.clubId();
            if (forClub == in.homeClubId()) {
                homeGoals++;
            } else {
                awayGoals++;
            }
            goalEvents.add(new GoalEvent(g.minute(), g.scorerId(), g.type() == GoalType.OWN_GOAL ? null : g.assistId(),
                    g.type(), forClub));
        }
        if (homeGoals != in.homeScore()) {
            errors.add(in.homeName() + " scored " + in.homeScore() + " but " + homeGoals + " goal(s) were entered for them "
                    + "(own goals count for the other club).");
        }
        if (awayGoals != in.awayScore()) {
            errors.add(in.awayName() + " scored " + in.awayScore() + " but " + awayGoals + " goal(s) were entered for them "
                    + "(own goals count for the other club).");
        }
        if (!errors.isEmpty()) {
            throw new MatchSheetException(errors);
        }

        // ---- stats and ratings
        List<PlayerLine> lines = new ArrayList<>();
        for (LineupEntry e : onSheet.values()) {
            SquadPlayer p = in.squad().get(e.playerId());
            boolean home = e.clubId() == in.homeClubId();
            int own = home ? in.homeScore() : in.awayScore();
            int conceded = home ? in.awayScore() : in.homeScore();
            int goals = (int) goalEvents.stream().filter(g -> g.scorerId() == p.id() && g.type() != GoalType.OWN_GOAL).count();
            int ownGoals = (int) goalEvents.stream().filter(g -> g.scorerId() == p.id() && g.type() == GoalType.OWN_GOAL).count();
            int assists = (int) goalEvents.stream().filter(g -> g.assistId() != null && g.assistId() == p.id()).count();
            int yellows = (int) cardEvents.stream().filter(c -> c.playerId() == p.id() && c.type() == CardType.YELLOW).count();
            boolean red = cardEvents.stream().anyMatch(c -> c.playerId() == p.id() && c.type() == CardType.RED);
            boolean defensive = p.position() == Position.GK || p.position() == Position.DEF;
            boolean cleanSheet = defensive && e.minutes() >= RatingCalculator.MIN_MINUTES_FOR_CLEAN_SHEET && conceded == 0;
            int saves = p.position() == Position.GK ? e.saves() : 0;
            BigDecimal rating = ratingCalculator.calculate(new RatingCalculator.MatchPerformance(p.position(), e.minutes(),
                    goals, assists, e.shotsOnTarget(), saves, ownGoals, yellows, red, cleanSheet,
                    RatingCalculator.resultFor(own, conceded)));
            lines.add(new PlayerLine(p, e.starter(), e.minutes(), goals, assists, e.shotsOnTarget(), saves, ownGoals,
                    yellows, red, cleanSheet, rating));
        }
        cardEvents.sort(Comparator.comparingInt(CardEvent::minute));
        goalEvents.sort(Comparator.comparingInt(GoalEvent::minute));
        return new Computed(List.copyOf(lines), List.copyOf(goalEvents), List.copyOf(cardEvents));
    }

    private static String playerName(SheetInput in, int id) {
        SquadPlayer p = in.squad().get(id);
        return p == null ? "Player #" + id : p.name();
    }

    // ===================================================================== save / edit

    public record SaveResult(Fixture fixture, boolean edited, int goals, int cards, List<String> warnings) {
    }

    @Transactional
    public SaveResult save(Integer fixtureId, MatchSheetForm form, UserPrincipal admin, String ip) {
        Fixture f = fixtureRepository.findByIdForUpdate(fixtureId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.matchResult.fixtureNotFound")));
        LocalDateTime now = LocalDateTime.now(clock);
        boolean edit = f.getStatus() == FixtureStatus.PLAYED;
        String editReason = form.getEditReason() == null ? "" : form.getEditReason().trim();
        if (edit) {
            checkEditable(f, now);
            if (editReason.length() < 5) {
                throw new BusinessRuleException(Msg.t("error.matchResult.editingASavedResultNeeds"));
            }
        } else {
            if (f.getStatus() == FixtureStatus.POSTPONED) {
                throw new BusinessRuleException(Msg.t("error.matchResult.theMatchIsPostponedReschedule"));
            }
            if (f.getMatchDate().isAfter(now)) {
                throw new BusinessRuleException(Msg.t("error.matchResult.theMatchHasNotBeen", ViewDates.dateTime(f.getMatchDate())));
            }
        }

        List<PlayerMatchStat> oldStats = edit ? statRepository.findFullByFixture(fixtureId) : List.of();
        List<DisciplineRecord> oldCards = edit ? disciplineRepository.findCardsOfFixture(fixtureId) : List.of();
        List<MatchGoal> oldGoals = edit ? goalRepository.findFullByFixture(fixtureId) : List.of();
        Set<Integer> onOldSheet = new HashSet<>();
        Map<Integer, PlayerMatchStat> oldByPlayer = new HashMap<>();
        for (PlayerMatchStat s : oldStats) {
            onOldSheet.add(s.getPlayer().getId());
            oldByPlayer.put(s.getPlayer().getId(), s);
        }

        SheetInput input = input(f, form, onOldSheet, oldStats);
        Computed c = validate(input);
        List<String> warnings = new ArrayList<>();
        for (PlayerLine l : c.lines()) {
            if (l.player().status() == PlayerStatus.INJURED) {
                warnings.add(l.player().name() + " is INJURED but was on the match sheet.");
            }
        }
        // Stage 16B: players without a valid pre-season checkup need an admin override with a reason
        String checkupOverride = form.getCheckupOverride() == null ? "" : form.getCheckupOverride().trim();
        List<String> noCheckup = new ArrayList<>();
        if (medicalService != null && !c.lines().isEmpty()) {
            Set<Integer> valid = medicalService.withValidCheckup(c.lines().stream().map(l -> l.player().id()).toList());
            c.lines().stream().filter(l -> !valid.contains(l.player().id()) && !onOldSheet.contains(l.player().id()))
                    .forEach(l -> noCheckup.add(l.player().name()));
        }
        if (!noCheckup.isEmpty()) {
            if (checkupOverride.length() < 5) {
                throw new BusinessRuleException(Msg.t("error.matchResult.noCheckup", String.join(", ", noCheckup)));
            }
            warnings.add(Msg.t("admin.matchSheet.checkupOverridden", String.join(", ", noCheckup)));
            auditService.log(admin.getId(), AuditAction.UPDATE, "fixtures", fixtureId, null,
                    AuditJson.of("checkupOverride", checkupOverride, "players", String.join(", ", noCheckup)), ip);
        }

        String oldJson = AuditJson.of("status", f.getStatus(), "homeScore", f.getHomeScore(), "awayScore", f.getAwayScore(),
                "goals", summaryOfGoals(oldGoals), "cards", summaryOfCards(oldCards), "players", oldStats.size());
        Set<Integer> cardPlayers = new HashSet<>();
        oldCards.forEach(d -> cardPlayers.add(d.getPlayer().getId()));
        c.cards().forEach(e -> cardPlayers.add(e.playerId()));

        if (edit) {
            int g = goalRepository.deleteByFixture(fixtureId);
            int s = statRepository.deleteByFixture(fixtureId);
            int d = disciplineRepository.deleteCardsOfFixture(fixtureId);
            auditService.log(admin.getId(), AuditAction.DELETE, "match_goals", fixtureId, AuditJson.of("rows", g), null, ip);
            auditService.log(admin.getId(), AuditAction.DELETE, "player_match_stats", fixtureId, AuditJson.of("rows", s), null, ip);
            auditService.log(admin.getId(), AuditAction.DELETE, "discipline_records", fixtureId, AuditJson.of("rows", d), null, ip);
            f = fixtureRepository.findByIdForUpdate(fixtureId).orElseThrow();   // the delete cleared the session
        }

        User enteredBy = userRepository.getReferenceById(admin.getId());
        f.setHomeScore(form.getHomeScore());
        f.setAwayScore(form.getAwayScore());
        f.setAttendance(form.getAttendance());
        f.setStatus(FixtureStatus.PLAYED);
        f.setResultEnteredBy(enteredBy);
        f.setResultEnteredAt(now);
        f.setResultEditReason(edit ? editReason : null);
        fixtureRepository.save(f);

        for (GoalEvent g : c.goals()) {
            MatchGoal goal = new MatchGoal();
            goal.setFixture(f);
            goal.setScorer(playerRepository.getReferenceById(g.scorerId()));
            goal.setAssistPlayer(g.assistId() == null ? null : playerRepository.getReferenceById(g.assistId()));
            goal.setClub(g.forClubId() == f.getHomeClub().getId() ? f.getHomeClub() : f.getAwayClub());
            goal.setMinute(g.minute());
            goal.setType(g.type());
            goalRepository.save(goal);
            auditService.log(admin.getId(), AuditAction.CREATE, "match_goals", goal.getId(), null,
                    AuditJson.of("fixture", fixtureId, "minute", g.minute(), "scorer", input.squad().get(g.scorerId()).name(),
                            "type", g.type(), "forClub", goal.getClub().getName()), ip);
        }
        for (PlayerLine l : c.lines()) {
            PlayerMatchStat s = new PlayerMatchStat();
            s.setFixture(f);
            s.setPlayer(playerRepository.getReferenceById(l.player().id()));
            s.setClub(l.player().clubId() == f.getHomeClub().getId() ? f.getHomeClub() : f.getAwayClub());
            s.setStarted(l.started());
            s.setMinutesPlayed(l.minutes());
            s.setGoals(l.goals());
            s.setAssists(l.assists());
            s.setShotsOnTarget(l.shotsOnTarget());
            s.setSaves(l.saves());
            s.setOwnGoals(l.ownGoals());
            s.setYellowCards(l.yellowCards());
            s.setRedCard(l.redCard());
            s.setCleanSheet(l.cleanSheet());
            s.setCalculatedRating(l.rating());
            PlayerMatchStat old = oldByPlayer.get(l.player().id());
            if (old != null && old.getAdjustedRating() != null) {
                s.setAdjustedRating(old.getAdjustedRating());
                s.setAdjustmentReason(old.getAdjustmentReason());
            }
            s.setEnteredBy(enteredBy);
            statRepository.save(s);
            auditService.log(admin.getId(), AuditAction.CREATE, "player_match_stats", s.getId(), null,
                    AuditJson.of("fixture", fixtureId, "player", l.player().name(), "minutes", l.minutes(), "goals", l.goals(),
                            "assists", l.assists(), "yellow", l.yellowCards(), "red", l.redCard(), "cleanSheet", l.cleanSheet(),
                            "rating", l.rating()), ip);
        }
        for (CardEvent e : c.cards()) {
            DisciplineRecord d = new DisciplineRecord();
            d.setPlayer(playerRepository.getReferenceById(e.playerId()));
            d.setFixture(f);
            d.setCardType(e.type());
            d.setMinute(e.minute());
            d.setManual(Boolean.FALSE);
            if (e.type() == CardType.RED) {
                d.setSuspensionMatches(e.secondYellow() ? suspensionCalculator.secondYellowBan() : suspensionCalculator.directRedBan());
                d.setReason(e.secondYellow() ? DisciplineService.REASON_SECOND_YELLOW : DisciplineService.REASON_DIRECT_RED);
            } else {
                d.setSuspensionMatches(0);   // the 5th-yellow ban is set by DisciplineService.recalculateYellowBans
            }
            disciplineRepository.save(d);
            auditService.log(admin.getId(), AuditAction.CREATE, "discipline_records", d.getId(), null,
                    AuditJson.of("fixture", fixtureId, "player", input.squad().get(e.playerId()).name(), "card", e.type(),
                            "minute", e.minute(), "secondYellow", e.secondYellow(), "suspension", d.getSuspensionMatches()), ip);
        }
        disciplineRepository.flush();
        disciplineService.recalculateAfterResult(f, cardPlayers, admin.getId(), ip);

        auditService.log(admin.getId(), AuditAction.UPDATE, "fixtures", fixtureId, oldJson,
                AuditJson.of("status", "PLAYED", "homeScore", f.getHomeScore(), "awayScore", f.getAwayScore(),
                        "goals", summaryOfGoals(c.goals(), input), "cards", c.cards().size(), "players", c.lines().size(),
                        "editReason", edit ? editReason : null), ip);
        publicCache.evictResults();
        return new SaveResult(f, edit, c.goals().size(), c.cards().size(), warnings);
    }

    private void checkEditable(Fixture f, LocalDateTime now) {
        if (f.getResultEnteredAt() == null) {
            throw new BusinessRuleException(Msg.t("error.matchResult.thisResultWasLoadedWith"));
        }
        LocalDateTime deadline = f.getResultEnteredAt().plusDays(app.match().editDays());
        if (now.isAfter(deadline)) {
            throw new BusinessRuleException(Msg.t("error.matchResult.aResultCanOnlyBe", app.match().editDays(), ViewDates.dateTime(f.getResultEnteredAt())));
        }
    }

    /** null when the result can be edited now, otherwise why not (for the page). */
    public String whyNotEditable(Fixture f) {
        try {
            if (f.getStatus() != FixtureStatus.PLAYED) {
                return null;
            }
            checkEditable(f, LocalDateTime.now(clock));
            return null;
        } catch (BusinessRuleException e) {
            return e.getMessage();
        }
    }

    public LocalDateTime editDeadline(Fixture f) {
        return f.getResultEnteredAt() == null ? null : f.getResultEnteredAt().plusDays(app.match().editDays());
    }

    /** Converts the form (only rows with a player) into the rule input. */
    private SheetInput input(Fixture f, MatchSheetForm form, Set<Integer> onOldSheet, List<PlayerMatchStat> oldStats) {
        Map<Integer, SquadPlayer> squad = new HashMap<>();
        for (Club club : List.of(f.getHomeClub(), f.getAwayClub())) {
            for (Player p : playerRepository.findByClubIdAndStatusInOrderByLastNameAscFirstNameAsc(club.getId(), SQUAD)) {
                squad.put(p.getId(), squadPlayer(p, club.getId()));
            }
        }
        for (PlayerMatchStat s : oldStats) {   // players of the saved sheet who left the club since
            squad.putIfAbsent(s.getPlayer().getId(), squadPlayer(s.getPlayer(), s.getClub().getId()));
        }
        List<LineupEntry> lineup = new ArrayList<>();
        addLineup(lineup, form.getHome(), f.getHomeClub().getId());
        addLineup(lineup, form.getAway(), f.getAwayClub().getId());
        List<GoalEntry> goals = new ArrayList<>();
        for (MatchSheetForm.GoalRow g : form.getGoals()) {
            if (g.getScorerId() != null) {
                goals.add(new GoalEntry(g.getMinute() == null ? 0 : g.getMinute(), g.getScorerId(), g.getAssistId(),
                        g.getType() == null ? GoalType.NORMAL : g.getType()));
            }
        }
        List<CardEntry> cards = new ArrayList<>();
        for (MatchSheetForm.CardRow c : form.getCards()) {
            if (c.getPlayerId() != null) {
                cards.add(new CardEntry(c.getPlayerId(), c.getMinute() == null ? 0 : c.getMinute(),
                        c.getType() == null ? CardType.YELLOW : c.getType()));
            }
        }
        return new SheetInput(f.getHomeClub().getId(), f.getHomeClub().getName(), f.getAwayClub().getId(),
                f.getAwayClub().getName(), form.getHomeScore(), form.getAwayScore(), squad, onOldSheet, lineup, goals, cards);
    }

    private static void addLineup(List<LineupEntry> lineup, List<MatchSheetForm.LineupRow> rows, int clubId) {
        for (MatchSheetForm.LineupRow r : rows) {
            if (r.getPlayerId() != null && r.onSheet()) {
                lineup.add(new LineupEntry(clubId, r.getPlayerId(), "STARTER".equals(r.getRole()),
                        r.getMinutes() == null ? 0 : r.getMinutes(), r.getShotsOnTarget() == null ? 0 : r.getShotsOnTarget(),
                        r.getSaves() == null ? 0 : r.getSaves()));
            }
        }
    }

    private static SquadPlayer squadPlayer(Player p, int clubId) {
        return new SquadPlayer(p.getId(), p.getFirstName() + " " + p.getLastName(), clubId, p.getPosition(), p.getStatus());
    }

    private static String summaryOfGoals(List<MatchGoal> goals) {
        StringBuilder sb = new StringBuilder();
        for (MatchGoal g : goals) {
            sb.append(sb.isEmpty() ? "" : ", ").append(g.getMinute()).append("' ").append(g.getScorer().getLastName())
                    .append(g.getType() == GoalType.OWN_GOAL ? " (OG)" : "");
        }
        return sb.toString();
    }

    private static String summaryOfGoals(List<GoalEvent> goals, SheetInput in) {
        StringBuilder sb = new StringBuilder();
        for (GoalEvent g : goals) {
            sb.append(sb.isEmpty() ? "" : ", ").append(g.minute()).append("' ").append(in.squad().get(g.scorerId()).name())
                    .append(g.type() == GoalType.OWN_GOAL ? " (OG)" : "");
        }
        return sb.toString();
    }

    private static String summaryOfCards(List<DisciplineRecord> cards) {
        StringBuilder sb = new StringBuilder();
        for (DisciplineRecord d : cards) {
            sb.append(sb.isEmpty() ? "" : ", ").append(d.getMinute()).append("' ").append(d.getPlayer().getLastName())
                    .append(' ').append(d.getCardType());
        }
        return sb.toString();
    }

    // ===================================================================== the page

    public record SquadRow(Player player, boolean injured, boolean suspended, boolean selectableWhileSuspended, boolean noCheckup) {
    }

    public record SheetView(Fixture fixture, List<SquadRow> homeSquad, List<SquadRow> awaySquad,
                            List<PlayerMatchStat> savedStats, List<MatchGoal> savedGoals, List<DisciplineRecord> savedCards,
                            boolean played, String notEditableReason, LocalDateTime editDeadline, boolean future) {
    }

    @Transactional(readOnly = true)
    public SheetView view(Integer fixtureId) {
        Fixture f = fixtureRepository.findFull(fixtureId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.matchResult.fixtureNotFound")));
        boolean played = f.getStatus() == FixtureStatus.PLAYED;
        List<PlayerMatchStat> stats = played ? statRepository.findFullByFixture(fixtureId) : List.of();
        Set<Integer> onSheet = new HashSet<>();
        stats.forEach(s -> onSheet.add(s.getPlayer().getId()));
        return new SheetView(f, squad(f.getHomeClub(), onSheet), squad(f.getAwayClub(), onSheet), stats,
                played ? goalRepository.findFullByFixture(fixtureId) : List.of(),
                played ? disciplineRepository.findCardsOfFixture(fixtureId) : List.of(),
                played, played ? whyNotEditable(f) : null, played ? editDeadline(f) : null,
                f.getMatchDate().isAfter(LocalDateTime.now(clock)));
    }

    private List<SquadRow> squad(Club club, Set<Integer> onSavedSheet) {
        List<Player> players = new ArrayList<>(playerRepository.findByClubIdAndStatusInOrderByLastNameAscFirstNameAsc(club.getId(), SQUAD));
        players.sort(Comparator.comparing(Player::getPosition)
                .thenComparing(p -> p.getShirtNumber() == null ? 999 : p.getShirtNumber()));
        Set<Integer> checked = medicalService == null ? null : medicalService.withValidCheckup(players.stream().map(Player::getId).toList());
        List<SquadRow> rows = new ArrayList<>();
        for (Player p : players) {
            rows.add(new SquadRow(p, p.getStatus() == PlayerStatus.INJURED, p.getStatus() == PlayerStatus.SUSPENDED,
                    onSavedSheet.contains(p.getId()), checked != null && !checked.contains(p.getId())));
        }
        return rows;
    }

    /** The form for the page: empty for a new result, filled from the saved data for an edit. */
    public MatchSheetForm form(SheetView v, int extraGoalRows, int extraCardRows) {
        MatchSheetForm form = new MatchSheetForm();
        Map<Integer, PlayerMatchStat> saved = new HashMap<>();
        v.savedStats().forEach(s -> saved.put(s.getPlayer().getId(), s));
        form.setHome(lineupRows(v.homeSquad(), saved));
        form.setAway(lineupRows(v.awaySquad(), saved));
        if (v.played()) {
            form.setHomeScore(v.fixture().getHomeScore());
            form.setAwayScore(v.fixture().getAwayScore());
            form.setAttendance(v.fixture().getAttendance());
            for (MatchGoal g : v.savedGoals()) {
                MatchSheetForm.GoalRow r = new MatchSheetForm.GoalRow();
                r.setMinute(g.getMinute());
                r.setScorerId(g.getScorer().getId());
                r.setAssistId(g.getAssistPlayer() == null ? null : g.getAssistPlayer().getId());
                r.setType(g.getType());
                form.getGoals().add(r);
            }
            for (DisciplineRecord d : v.savedCards()) {
                MatchSheetForm.CardRow r = new MatchSheetForm.CardRow();
                r.setPlayerId(d.getPlayer().getId());
                r.setMinute(d.getMinute());
                // a second yellow is saved as RED; on the form it is the player's second YELLOW again
                r.setType(DisciplineService.REASON_SECOND_YELLOW.equals(d.getReason()) ? CardType.YELLOW : d.getCardType());
                form.getCards().add(r);
            }
        }
        padRows(form, extraGoalRows, extraCardRows);
        return form;
    }

    /** Empty goal / card rows at the end of the lists (the page shows them as blank lines). */
    public static void padRows(MatchSheetForm form, int goalRows, int cardRows) {
        for (int i = 0; i < goalRows; i++) {
            form.getGoals().add(new MatchSheetForm.GoalRow());
        }
        for (int i = 0; i < cardRows; i++) {
            form.getCards().add(new MatchSheetForm.CardRow());
        }
    }

    private static List<MatchSheetForm.LineupRow> lineupRows(List<SquadRow> squad, Map<Integer, PlayerMatchStat> saved) {
        List<MatchSheetForm.LineupRow> rows = new ArrayList<>();
        for (SquadRow s : squad) {
            MatchSheetForm.LineupRow r = new MatchSheetForm.LineupRow();
            r.setPlayerId(s.player().getId());
            PlayerMatchStat st = saved.get(s.player().getId());
            if (st != null) {
                r.setRole(Boolean.TRUE.equals(st.getStarted()) ? "STARTER" : "SUB");
                r.setMinutes(st.getMinutesPlayed());
                r.setShotsOnTarget(st.getShotsOnTarget());
                r.setSaves(st.getSaves());
            }
            rows.add(r);
        }
        return rows;
    }

    // ===================================================================== rating adjustment

    /** The admin's adjusted rating (1.0 - 10.0, reason required). Returns the fixture id. */
    @Transactional
    public Integer adjustRating(Integer statId, RatingAdjustForm form, Integer adminId, String ip) {
        PlayerMatchStat s = statRepository.findById(statId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.matchResult.playerMatchStatsNotFound")));
        Integer fixtureId = s.getFixture().getId();
        String player = s.getPlayer().getFirstName() + " " + s.getPlayer().getLastName();
        String old = AuditJson.of("calculatedRating", s.getCalculatedRating(), "adjustedRating", s.getAdjustedRating(),
                "reason", s.getAdjustmentReason());
        BigDecimal rating = form.getRating().setScale(1, java.math.RoundingMode.HALF_UP);
        statRepository.adjust(statId, rating, form.getReason().trim());
        auditService.log(adminId, AuditAction.UPDATE, "player_match_stats", statId, old,
                AuditJson.of("player", player, "adjustedRating", rating, "reason", form.getReason().trim()), ip);
        publicCache.evictResults();
        return fixtureId;
    }
}
