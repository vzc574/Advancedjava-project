package et.epl.service;

import et.epl.dto.StandingRow;
import et.epl.dto.players.PlayerStatRows.CardRow;
import et.epl.dto.players.PlayerStatRows.MonthTotal;
import et.epl.dto.players.PlayerStatRows.SeasonTotal;
import et.epl.entity.enums.AwardType;
import et.epl.repository.PlayerStatsQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Suggestions shown next to the admin forms (the admin always decides and confirms):
 * <ul>
 *   <li>TOP_SCORER: most goals; equal goals → fewer minutes.</li>
 *   <li>PLAYER_OF_THE_MONTH: best average rating in that calendar month, at least {@link #MONTH_MIN_MATCHES} rated matches.</li>
 *   <li>BEST_GOALKEEPER: most clean sheets, then best average rating.</li>
 *   <li>YOUNG_PLAYER: best overall rating of a player under {@link #YOUNG_AGE} on the first day of the season.</li>
 *   <li>League champion: the leader of the final table, ONLY when every fixture of the season is PLAYED.</li>
 * </ul>
 * The ranking rules are static methods (unit-tested without a database); the data comes from MySQL aggregates.
 */
@Service
@Transactional(readOnly = true)
public class AwardSuggestionService {

    public static final int MONTH_MIN_MATCHES = 2;
    public static final int YOUNG_AGE = 21;

    private final PlayerStatsQueries queries;
    private final OverallRatingCalculator calculator;
    private final StandingsService standingsService;
    private final SettingsService settings;

    public AwardSuggestionService(PlayerStatsQueries queries, OverallRatingCalculator calculator,
                                  StandingsService standingsService, SettingsService settings) {
        this.queries = queries;
        this.calculator = calculator;
        this.standingsService = standingsService;
        this.settings = settings;
    }

    /** A suggested winner: the reason is a short text in the current language. */
    public record Suggestion(AwardType award, Integer month, int playerId, String playerName, int clubId, String clubName,
                             String reason) {
    }

    /** A young player candidate: age on the first day of the season and the overall rating. */
    public record YoungCandidate(int playerId, String playerName, int clubId, String clubName, int age,
                                 long appearances, BigDecimal overall) {
    }

    /** Champion of a season: complete = every fixture PLAYED; leader only when complete. */
    public record ChampionSuggestion(String season, long total, long played, boolean complete, StandingRow leader) {
    }

    // ===================================================================== with data

    /** The suggestions for a season (POTM for the given month, when a month is given). */
    public List<Suggestion> suggestions(String season, Integer month) {
        LocalDate start = settings.startOf(season);
        List<SeasonTotal> totals = queries.seasonTotals(season, start);
        List<Suggestion> out = new ArrayList<>();
        topScorer(totals).ifPresent(t -> out.add(new Suggestion(AwardType.TOP_SCORER, null, t.playerId(), t.playerName(),
                t.clubId(), t.clubName(), Msg.t("awards.reason.topScorer", t.goals(), t.minutes()))));
        if (month != null && month >= 1 && month <= 12) {
            int year = yearOfMonth(start, month);
            playerOfTheMonth(queries.monthTotals(season, year, month)).ifPresent(m -> out.add(new Suggestion(
                    AwardType.PLAYER_OF_THE_MONTH, month, m.playerId(), m.playerName(), m.clubId(), m.clubName(),
                    Msg.t("awards.reason.month", m.averageRating().setScale(2, RoundingMode.HALF_UP), m.matches()))));
        }
        bestGoalkeeper(totals).ifPresent(t -> out.add(new Suggestion(AwardType.BEST_GOALKEEPER, null, t.playerId(),
                t.playerName(), t.clubId(), t.clubName(), Msg.t("awards.reason.goalkeeper", t.cleanSheets(),
                t.averageRating() == null ? "-" : t.averageRating().setScale(2, RoundingMode.HALF_UP)))));
        youngPlayer(youngCandidates(season, totals)).ifPresent(y -> out.add(new Suggestion(AwardType.YOUNG_PLAYER, null,
                y.playerId(), y.playerName(), y.clubId(), y.clubName(), Msg.t("awards.reason.young", y.overall(), y.age()))));
        return out;
    }

    private List<YoungCandidate> youngCandidates(String season, List<SeasonTotal> totals) {
        Map<Integer, SeasonTotal> byPlayer = new HashMap<>();
        totals.forEach(t -> byPlayer.put(t.playerId(), t));
        List<YoungCandidate> list = new ArrayList<>();
        for (CardRow r : queries.ratingInputsOfSeason(season)) {
            SeasonTotal t = byPlayer.get(r.id());
            if (t == null) {
                continue;
            }
            BigDecimal overall = calculator.overall(r.formAverage(), r.seasonAverage(), r.careerAverage(), r.ratedMatches());
            list.add(new YoungCandidate(t.playerId(), t.playerName(), t.clubId(), t.clubName(), t.ageAtSeasonStart(),
                    t.appearances(), overall));
        }
        return list;
    }

    /** The champion suggestion for the LEAGUE trophy. */
    public ChampionSuggestion champion(String season) {
        long[] counts = queries.fixtureCounts(season);
        boolean complete = seasonComplete(counts[0], counts[1]);
        StandingRow leader = null;
        if (complete) {
            List<StandingRow> table = standingsService.table(season);
            leader = table.isEmpty() ? null : table.get(0);
        }
        return new ChampionSuggestion(season, counts[0], counts[1], complete, leader);
    }

    /** Calendar year of a month of the season: months before the start month belong to the second year. */
    static int yearOfMonth(LocalDate seasonStart, int month) {
        return month >= seasonStart.getMonthValue() ? seasonStart.getYear() : seasonStart.getYear() + 1;
    }

    // ===================================================================== rules (static, unit-tested)

    /** Most goals (> 0); equal goals: fewer minutes; then name. */
    public static Optional<SeasonTotal> topScorer(List<SeasonTotal> totals) {
        return totals.stream().filter(t -> t.goals() > 0)
                .min(Comparator.comparingLong(SeasonTotal::goals).reversed()
                        .thenComparingLong(SeasonTotal::minutes).thenComparing(SeasonTotal::playerName));
    }

    /** Best average rating with at least 2 rated matches in the month; equal: more matches; then name. */
    public static Optional<MonthTotal> playerOfTheMonth(List<MonthTotal> totals) {
        return totals.stream().filter(m -> m.matches() >= MONTH_MIN_MATCHES && m.averageRating() != null)
                .min(Comparator.comparing(MonthTotal::averageRating).reversed()
                        .thenComparing(Comparator.comparingLong(MonthTotal::matches).reversed())
                        .thenComparing(MonthTotal::playerName));
    }

    /** Goalkeepers with appearances: most clean sheets, then best average rating; then name. */
    public static Optional<SeasonTotal> bestGoalkeeper(List<SeasonTotal> totals) {
        return totals.stream().filter(t -> "GK".equals(t.position()) && t.appearances() > 0)
                .min(Comparator.comparingLong(SeasonTotal::cleanSheets).reversed()
                        .thenComparing(SeasonTotal::averageRating, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(SeasonTotal::playerName));
    }

    /** Under 21 on the first day of the season, with an overall rating: best overall; equal: more appearances. */
    public static Optional<YoungCandidate> youngPlayer(List<YoungCandidate> candidates) {
        return candidates.stream().filter(c -> c.age() < YOUNG_AGE && c.overall() != null)
                .min(Comparator.comparing(YoungCandidate::overall).reversed()
                        .thenComparing(Comparator.comparingLong(YoungCandidate::appearances).reversed())
                        .thenComparing(YoungCandidate::playerName));
    }

    /** A season is complete when it has fixtures and all of them are PLAYED. */
    public static boolean seasonComplete(long totalFixtures, long playedFixtures) {
        return totalFixtures > 0 && playedFixtures == totalFixtures;
    }
}
