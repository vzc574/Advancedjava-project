package et.epl.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import et.epl.entity.Fixture;
import et.epl.entity.enums.FixtureStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface FixtureRepository extends JpaRepository<Fixture, Integer> {

    // fixtures page
    List<Fixture> findBySeasonOrderByWeekAscMatchDateAsc(String season);

    List<Fixture> findBySeasonAndWeekOrderByMatchDateAsc(String season, Integer week);

    List<Fixture> findByStatus(FixtureStatus status);

    // one club's matches, home and away
    @Query("SELECT f FROM Fixture f WHERE f.homeClub.id = :clubId OR f.awayClub.id = :clubId ORDER BY f.matchDate")
    List<Fixture> findByClub(@Param("clubId") Integer clubId);

    /** Travel: upcoming AWAY matches of a club, with the home club and the stadium (for the destination). */
    @Query("SELECT f FROM Fixture f JOIN FETCH f.homeClub LEFT JOIN FETCH f.stadium "
            + "WHERE f.awayClub.id = :clubId AND f.status = :status AND f.matchDate >= :now ORDER BY f.matchDate")
    List<Fixture> findUpcomingAway(@Param("clubId") Integer clubId, @Param("status") FixtureStatus status,
                                   @Param("now") LocalDateTime now);

    // next match
    Optional<Fixture> findFirstByStatusAndMatchDateAfterOrderByMatchDateAsc(FixtureStatus status, LocalDateTime after);

    // ===================================================================== Stage 11

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM Fixture f JOIN FETCH f.homeClub JOIN FETCH f.awayClub LEFT JOIN FETCH f.stadium WHERE f.id = :id")
    Optional<Fixture> findByIdForUpdate(@Param("id") Integer id);

    @Query("SELECT f FROM Fixture f JOIN FETCH f.homeClub JOIN FETCH f.awayClub LEFT JOIN FETCH f.stadium "
            + "LEFT JOIN FETCH f.resultEnteredBy WHERE f.id = :id")
    Optional<Fixture> findFull(@Param("id") Integer id);

    boolean existsBySeason(String season);

    /** admin/fixtures: every filter optional (null = all). */
    @Query("SELECT f FROM Fixture f JOIN FETCH f.homeClub JOIN FETCH f.awayClub LEFT JOIN FETCH f.stadium "
            + "WHERE (:season IS NULL OR f.season = :season) AND (:week IS NULL OR f.week = :week) "
            + "AND (:clubId IS NULL OR f.homeClub.id = :clubId OR f.awayClub.id = :clubId) "
            + "AND (:status IS NULL OR f.status = :status) ORDER BY f.week, f.matchDate, f.id")
    List<Fixture> search(@Param("season") String season, @Param("week") Integer week, @Param("clubId") Integer clubId,
                         @Param("status") FixtureStatus status);

    /** The club's PLAYED matches in time order (bans are served in these). */
    @Query("SELECT f FROM Fixture f WHERE (f.homeClub.id = :clubId OR f.awayClub.id = :clubId) "
            + "AND f.status = et.epl.entity.enums.FixtureStatus.PLAYED ORDER BY f.matchDate, f.id")
    List<Fixture> findPlayedByClub(@Param("clubId") Integer clubId);

    /** A club already has a (not postponed) match in this week of the season. */
    @Query("SELECT COUNT(f) FROM Fixture f WHERE f.season = :season AND f.week = :week "
            + "AND (f.homeClub.id = :clubId OR f.awayClub.id = :clubId) AND (:excludeId IS NULL OR f.id <> :excludeId)")
    long countClubInWeek(@Param("season") String season, @Param("week") Integer week, @Param("clubId") Integer clubId,
                         @Param("excludeId") Integer excludeId);

    /** Other (not postponed) matches in the same stadium on the same day. */
    @Query("SELECT f FROM Fixture f JOIN FETCH f.homeClub JOIN FETCH f.awayClub WHERE f.stadium.id = :stadiumId "
            + "AND f.matchDate >= :dayStart AND f.matchDate < :dayEnd "
            + "AND f.status <> et.epl.entity.enums.FixtureStatus.POSTPONED AND (:excludeId IS NULL OR f.id <> :excludeId)")
    List<Fixture> findSameStadiumSameDay(@Param("stadiumId") Integer stadiumId, @Param("dayStart") LocalDateTime dayStart,
                                         @Param("dayEnd") LocalDateTime dayEnd, @Param("excludeId") Integer excludeId);

    @Query("SELECT DISTINCT f.season FROM Fixture f ORDER BY f.season DESC")
    List<String> findSeasons();

    // ===================================================================== Stage 15A: ticketing

    /** Fixtures whose ticket sale is open and that are still to come (public /tickets). */
    @Query("SELECT f FROM Fixture f JOIN FETCH f.homeClub JOIN FETCH f.awayClub LEFT JOIN FETCH f.stadium "
            + "WHERE f.ticketSalesOpen = true AND f.status = et.epl.entity.enums.FixtureStatus.SCHEDULED "
            + "AND f.matchDate > :now ORDER BY f.matchDate")
    List<Fixture> findOnSale(@Param("now") java.time.LocalDateTime now);

    /** The HOME fixtures of a club from a moment on (director/ticketing). */
    @Query("SELECT f FROM Fixture f JOIN FETCH f.homeClub JOIN FETCH f.awayClub LEFT JOIN FETCH f.stadium "
            + "WHERE f.homeClub.id = :clubId AND f.matchDate >= :from ORDER BY f.matchDate")
    List<Fixture> findHomeFrom(@Param("clubId") Integer clubId, @Param("from") java.time.LocalDateTime from);

    /** Stage 16A: SCHEDULED fixtures from a moment on (admin/referee-assignments). */
    @Query("SELECT f FROM Fixture f JOIN FETCH f.homeClub JOIN FETCH f.awayClub LEFT JOIN FETCH f.stadium "
            + "WHERE f.status = et.epl.entity.enums.FixtureStatus.SCHEDULED AND f.matchDate >= :from ORDER BY f.matchDate, f.id")
    List<Fixture> findScheduledFrom(@Param("from") java.time.LocalDateTime from);

    /** Stage 16A: a club's fixtures (home and away) from a moment on, with both clubs (director/officials). */
    @Query("SELECT f FROM Fixture f JOIN FETCH f.homeClub JOIN FETCH f.awayClub LEFT JOIN FETCH f.stadium "
            + "WHERE (f.homeClub.id = :clubId OR f.awayClub.id = :clubId) AND f.matchDate >= :from ORDER BY f.matchDate")
    List<Fixture> findClubFrom(@Param("clubId") Integer clubId, @Param("from") java.time.LocalDateTime from);

    /** Stage 16A: PLAYED fixtures of a season, newest first (ratings on admin/referee-assignments). */
    @Query("SELECT f FROM Fixture f JOIN FETCH f.homeClub JOIN FETCH f.awayClub "
            + "WHERE f.status = et.epl.entity.enums.FixtureStatus.PLAYED AND f.season = :season ORDER BY f.matchDate DESC")
    List<Fixture> findPlayedInSeason(@Param("season") String season);

    /** Stage 16A: all fixtures of a season with both clubs, newest first (integrity report form). */
    @Query("SELECT f FROM Fixture f JOIN FETCH f.homeClub JOIN FETCH f.awayClub WHERE f.season = :season ORDER BY f.matchDate DESC")
    List<Fixture> findSeasonWithClubs(@Param("season") String season);
}
