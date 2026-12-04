package et.epl.service;

import et.epl.config.CacheConfig;
import et.epl.dto.StandingRow;
import et.epl.dto.TopScorerRow;
import et.epl.entity.view.TopScorer;
import et.epl.repository.LeagueQueries;
import et.epl.repository.LeagueQueries.ClubScore;
import et.epl.repository.TopScorerRepository;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The league table (v_standings + every club, sorted in Java) and the top scorers (v_top_scorers).
 * Both are cached for up to 5 minutes (see PublicCacheService).
 */
@Service
@Transactional(readOnly = true)
public class StandingsService {

    private final LeagueQueries leagueQueries;
    private final TopScorerRepository topScorerRepository;

    public StandingsService(LeagueQueries leagueQueries, TopScorerRepository topScorerRepository) {
        this.leagueQueries = leagueQueries;
        this.topScorerRepository = topScorerRepository;
    }

    /** The full table of a season, positions 1..n, with the form (last 5 results). */
    @Cacheable(cacheNames = CacheConfig.STANDINGS, key = "#season")
    public List<StandingRow> table(String season) {
        Map<Integer, List<ClubScore>> scores = leagueQueries.lastFiveScores(season);
        List<StandingRow> rows = new ArrayList<>();
        for (StandingRow row : leagueQueries.standingsUnsorted(season)) {
            rows.add(row.withForm(StandingsCalculator.form(scores.getOrDefault(row.clubId(), List.of()))));
        }
        return List.copyOf(StandingsCalculator.sortAndRank(rows));
    }

    /** The first N top scorers of a season. */
    @Cacheable(cacheNames = CacheConfig.TOP_SCORERS, key = "#season + ':' + #limit")
    public List<TopScorerRow> topScorers(String season, int limit) {
        return topScorerRepository.findBySeasonOrderByPositionAscPlayerNameAsc(season, PageRequest.of(0, limit))
                .stream().map(StandingsService::row).toList();
    }

    /** The top scorers of one club (not cached: used on logged-in dashboards). */
    public List<TopScorerRow> clubTopScorers(String season, Integer clubId, int limit) {
        return topScorerRepository.findBySeasonAndClubIdOrderByGoalsDescAssistsDescPlayerNameAsc(season, clubId,
                PageRequest.of(0, limit)).stream().map(StandingsService::row).toList();
    }

    private static TopScorerRow row(TopScorer t) {
        return new TopScorerRow(t.getPosition(), t.getPlayerId(), t.getPlayerName(), t.getClubId(), t.getClubName(),
                t.getGoals(), t.getAssists(), t.getAppearances());
    }
}
