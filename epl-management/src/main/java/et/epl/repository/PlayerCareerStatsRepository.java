package et.epl.repository;

import et.epl.entity.view.PlayerCareerStats;

/** Read-only: MySQL view v_player_career_stats (id = player id). Use findById(playerId). */
public interface PlayerCareerStatsRepository extends ReadOnlyRepository<PlayerCareerStats, Integer> {
}
