package et.epl.repository;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import et.epl.entity.DisciplineRecord;
import et.epl.entity.enums.CardType;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DisciplineRecordRepository extends JpaRepository<DisciplineRecord, Integer> {

    List<DisciplineRecord> findByPlayerId(Integer playerId);

    // 5th yellow card -> suspension
    long countByPlayerIdAndCardType(Integer playerId, CardType cardType);

    List<DisciplineRecord> findByFixtureId(Integer fixtureId);

    // ===================================================================== Stage 11

    /** Card records of a match (not the admin's manual rows): deleted and re-created when a result is edited. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM DisciplineRecord d WHERE d.fixture.id = :fixtureId AND d.manual = false")
    int deleteCardsOfFixture(@Param("fixtureId") Integer fixtureId);

    @Query("SELECT d FROM DisciplineRecord d JOIN FETCH d.player WHERE d.fixture.id = :fixtureId AND d.manual = false "
            + "ORDER BY d.minute, d.id")
    List<DisciplineRecord> findCardsOfFixture(@Param("fixtureId") Integer fixtureId);

    /** Every record of a player with its fixture (for the ban calculation). */
    @Query("SELECT d FROM DisciplineRecord d JOIN FETCH d.fixture f WHERE d.player.id = :playerId ORDER BY f.matchDate, f.id, d.id")
    List<DisciplineRecord> findAllOfPlayer(@Param("playerId") Integer playerId);

    /** Yellow cards (not manual) of a player in one season, in time order: the 5th, 10th ... gives a ban. */
    @Query("SELECT d FROM DisciplineRecord d JOIN FETCH d.fixture f WHERE d.player.id = :playerId AND f.season = :season "
            + "AND d.manual = false AND d.cardType = et.epl.entity.enums.CardType.YELLOW ORDER BY f.matchDate, f.id, d.minute, d.id")
    List<DisciplineRecord> findSeasonYellows(@Param("playerId") Integer playerId, @Param("season") String season);

    @Query("SELECT DISTINCT d.player.id FROM DisciplineRecord d WHERE d.player.club.id = :clubId")
    List<Integer> findPlayerIdsOfClub(@Param("clubId") Integer clubId);

    @Query("SELECT DISTINCT d.player.id FROM DisciplineRecord d WHERE d.suspensionMatches <> 0")
    List<Integer> findPlayerIdsWithBans();

    /** admin/discipline history: every filter optional. kind: YELLOW, RED, MANUAL or null. */
    @Query("SELECT d FROM DisciplineRecord d JOIN FETCH d.player p LEFT JOIN FETCH p.club JOIN FETCH d.fixture f "
            + "JOIN FETCH f.homeClub JOIN FETCH f.awayClub LEFT JOIN FETCH d.addedBy "
            + "WHERE (:season IS NULL OR f.season = :season) AND (:clubId IS NULL OR p.club.id = :clubId) "
            + "AND (:kind IS NULL OR (:kind = 'MANUAL' AND d.manual = true) "
            + "     OR (:kind <> 'MANUAL' AND d.manual = false AND CAST(d.cardType AS string) = :kind)) "
            + "ORDER BY f.matchDate DESC, d.id DESC")
    List<DisciplineRecord> search(@Param("season") String season, @Param("clubId") Integer clubId, @Param("kind") String kind);

    /** Yellow cards per player in a season: [playerId, count]. */
    @Query("SELECT d.player.id, COUNT(d) FROM DisciplineRecord d WHERE d.fixture.season = :season AND d.manual = false "
            + "AND d.cardType = et.epl.entity.enums.CardType.YELLOW GROUP BY d.player.id")
    List<Object[]> countYellowsBySeason(@Param("season") String season);
}
