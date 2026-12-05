package et.epl.repository;

import et.epl.entity.RefereeAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface RefereeAssignmentRepository extends JpaRepository<RefereeAssignment, Integer> {

    String FULL = "SELECT a FROM RefereeAssignment a JOIN FETCH a.referee r JOIN FETCH r.user "
            + "JOIN FETCH a.fixture f JOIN FETCH f.homeClub JOIN FETCH f.awayClub ";

    /** Every row of a fixture (active and history), newest first. */
    @Query(FULL + "WHERE f.id = :fixtureId ORDER BY a.assignedAt DESC, a.id DESC")
    List<RefereeAssignment> findByFixture(@Param("fixtureId") Integer fixtureId);

    /** The active officials (ASSIGNED / CONFIRMED) of a fixture. */
    @Query(FULL + "WHERE f.id = :fixtureId AND a.status IN (et.epl.entity.enums.AssignmentStatus.ASSIGNED, et.epl.entity.enums.AssignmentStatus.CONFIRMED)")
    List<RefereeAssignment> findActiveByFixture(@Param("fixtureId") Integer fixtureId);

    /** Active officials of several fixtures (public pages). */
    @Query(FULL + "WHERE f.id IN :fixtureIds AND a.status IN (et.epl.entity.enums.AssignmentStatus.ASSIGNED, et.epl.entity.enums.AssignmentStatus.CONFIRMED)")
    List<RefereeAssignment> findActiveByFixtures(@Param("fixtureIds") List<Integer> fixtureIds);

    /** Every row of a referee, newest match first (portal). */
    @Query(FULL + "WHERE r.id = :refereeId ORDER BY f.matchDate DESC")
    List<RefereeAssignment> findByReferee(@Param("refereeId") Integer refereeId);

    /** Active assignments of every referee between two times (double booking and rest days). */
    @Query(FULL + "WHERE a.status IN (et.epl.entity.enums.AssignmentStatus.ASSIGNED, et.epl.entity.enums.AssignmentStatus.CONFIRMED) AND f.matchDate >= :from AND f.matchDate < :to "
            + "AND f.status <> et.epl.entity.enums.FixtureStatus.POSTPONED")
    List<RefereeAssignment> findActiveBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Active assignments of a season (fairness and rotation). */
    @Query(FULL + "WHERE a.status IN (et.epl.entity.enums.AssignmentStatus.ASSIGNED, et.epl.entity.enums.AssignmentStatus.CONFIRMED) AND f.season = :season")
    List<RefereeAssignment> findActiveBySeason(@Param("season") String season);

    /** Active, not yet published assignments whose fixture starts before the given time (publication job). */
    @Query("SELECT a FROM RefereeAssignment a WHERE a.published = false AND a.status IN (et.epl.entity.enums.AssignmentStatus.ASSIGNED, et.epl.entity.enums.AssignmentStatus.CONFIRMED) "
            + "AND a.fixture.matchDate <= :until")
    List<RefereeAssignment> findToPublish(@Param("until") LocalDateTime until);

    /** Active assignments of played fixtures whose fee is not paid yet (admin list). */
    @Query(FULL + "WHERE a.status IN (et.epl.entity.enums.AssignmentStatus.ASSIGNED, et.epl.entity.enums.AssignmentStatus.CONFIRMED) AND a.feePaid = false "
            + "AND f.status = et.epl.entity.enums.FixtureStatus.PLAYED ORDER BY f.matchDate, a.role")
    List<RefereeAssignment> findUnpaidFees();

    /** Fixtures with a DECLINED row and no active official in that role. */
    @Query(FULL + "WHERE a.status = et.epl.entity.enums.AssignmentStatus.DECLINED AND f.matchDate > :now AND NOT EXISTS (SELECT 1 FROM RefereeAssignment b "
            + "WHERE b.fixture = a.fixture AND b.role = a.role AND b.status IN (et.epl.entity.enums.AssignmentStatus.ASSIGNED, et.epl.entity.enums.AssignmentStatus.CONFIRMED)) ORDER BY f.matchDate")
    List<RefereeAssignment> findOpenDeclines(@Param("now") LocalDateTime now);
}
