package et.epl.repository;

import et.epl.entity.view.PlayerSeasonStats;

import java.util.List;

/** Read-only: MySQL view v_player_season_stats. */
public interface PlayerSeasonStatsRepository extends ReadOnlyRepository<PlayerSeasonStats, String> {

    List<PlayerSeasonStats> findByPlayerIdOrderBySeasonDesc(Integer playerId);

    // club squad statistics for a season, best rated first
    List<PlayerSeasonStats> findByClubIdAndSeasonOrderByAverageRatingDesc(Integer clubId, String season);
}
