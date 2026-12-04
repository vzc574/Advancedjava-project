package et.epl.repository;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import et.epl.entity.PlayerMatchStat;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * player_match_stats: insert a row per player per match; afterwards only adjustedRating
 * and adjustmentReason may be changed (see the PlayerMatchStat entity).
 */
public interface PlayerMatchStatRepository extends JpaRepository<PlayerMatchStat, Integer> {

    // match report
    List<PlayerMatchStat> findByFixtureIdOrderByClubIdAscMinutesPlayedDesc(Integer fixtureId);

    // player profile: newest match first
    List<PlayerMatchStat> findByPlayerIdOrderByFixtureMatchDateDesc(Integer playerId);

    Optional<PlayerMatchStat> findByFixtureIdAndPlayerId(Integer fixtureId, Integer playerId);

    boolean existsByFixtureIdAndPlayerId(Integer fixtureId, Integer playerId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM PlayerMatchStat s WHERE s.fixture.id = :fixtureId")
    int deleteByFixture(@Param("fixtureId") Integer fixtureId);

    @Query("SELECT s FROM PlayerMatchStat s JOIN FETCH s.player WHERE s.fixture.id = :fixtureId ORDER BY s.club.id, s.started DESC, s.id")
    List<PlayerMatchStat> findFullByFixture(@Param("fixtureId") Integer fixtureId);

    /** Only the two admin columns change (the other columns are updatable = false; epl_app has a column grant). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE PlayerMatchStat s SET s.adjustedRating = :rating, s.adjustmentReason = :reason WHERE s.id = :id")
    int adjust(@Param("id") Integer id, @Param("rating") java.math.BigDecimal rating, @Param("reason") String reason);
}
