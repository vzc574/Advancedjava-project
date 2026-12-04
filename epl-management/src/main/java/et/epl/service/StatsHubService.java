package et.epl.service;

import et.epl.config.CacheConfig;
import et.epl.dto.players.PlayerStatRows.HubRow;
import et.epl.repository.PlayerStatsQueries;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/**
 * The /stats page: top 20 of six tables for a season. The season rows (one per player and club) come from the view
 * v_player_season_stats in one query; the result is cached per season and cleared with the match results.
 */
@Service
@Transactional(readOnly = true)
public class StatsHubService {

    public static final int TOP = 20;

    private final PlayerStatsQueries queries;
    private final SettingsService settings;

    public StatsHubService(PlayerStatsQueries queries, SettingsService settings) {
        this.queries = queries;
        this.settings = settings;
    }

    /** One table: rank (equal values share a rank), the row and the value shown. */
    public record Entry(int rank, HubRow row, String value) {
    }

    public record Hub(String season, List<String> seasons, int minAppearances, List<Entry> topScorers,
                      List<Entry> topAssists, List<Entry> bestRating, List<Entry> cleanSheets, List<Entry> yellowCards,
                      List<Entry> redCards) {
    }

    @Cacheable(cacheNames = CacheConfig.STATS_HUB, key = "#season")
    public Hub hub(String season) {
        List<HubRow> rows = queries.hubRows(season);
        int min = settings.statsMinAppearances();
        List<String> seasons = new ArrayList<>(queries.seasons());
        if (!seasons.contains(settings.currentSeason())) {
            seasons.add(0, settings.currentSeason());
        }
        return new Hub(season, seasons, min,
                counted(rows, HubRow::goals, r -> true),
                counted(rows, HubRow::assists, r -> true),
                bestRating(rows, min),
                counted(rows, HubRow::cleanSheets, r -> "GK".equals(r.position())),
                counted(rows, HubRow::yellowCards, r -> true),
                counted(rows, HubRow::redCards, r -> true));
    }

    /** The season shown: the requested one if it has fixtures (or is the current one), otherwise the current one. */
    public String seasonOrCurrent(String season) {
        String current = settings.currentSeason();
        if (season == null || season.isBlank()) {
            return current;
        }
        return queries.seasons().contains(season) ? season : current;
    }

    /** Highest value first; equal values: fewer minutes first (more efficient), then name. Zero values are left out. */
    static List<Entry> counted(List<HubRow> rows, ToLongFunction<HubRow> value, Predicate<HubRow> filter) {
        List<HubRow> sorted = rows.stream().filter(filter).filter(r -> value.applyAsLong(r) > 0)
                .sorted(Comparator.comparingLong(value).reversed()
                        .thenComparingLong(HubRow::minutes).thenComparing(HubRow::playerName))
                .limit(TOP).toList();
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            long v = value.applyAsLong(sorted.get(i));
            int rank = i > 0 && value.applyAsLong(sorted.get(i - 1)) == v ? out.get(i - 1).rank() : i + 1;
            out.add(new Entry(rank, sorted.get(i), String.valueOf(v)));
        }
        return out;
    }

    /** Best average rating with at least {@code min} appearances; equal ratings: more appearances first. */
    static List<Entry> bestRating(List<HubRow> rows, int min) {
        List<HubRow> sorted = rows.stream().filter(r -> r.averageRating() != null && r.appearances() >= min)
                .sorted(Comparator.comparing(HubRow::averageRating).reversed()
                        .thenComparing(Comparator.comparingLong(HubRow::appearances).reversed())
                        .thenComparing(HubRow::playerName))
                .limit(TOP).toList();
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            var v = sorted.get(i).averageRating().setScale(2, java.math.RoundingMode.HALF_UP);
            int rank = i > 0 && sorted.get(i - 1).averageRating().compareTo(sorted.get(i).averageRating()) == 0
                    ? out.get(i - 1).rank() : i + 1;
            out.add(new Entry(rank, sorted.get(i), v.toPlainString()));
        }
        return out;
    }
}
