package et.epl.repository;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import et.epl.entity.MatchGoal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MatchGoalRepository extends JpaRepository<MatchGoal, Integer> {

    // goals of a match in time order
    List<MatchGoal> findByFixtureIdOrderByMinuteAsc(Integer fixtureId);

    List<MatchGoal> findByScorerIdOrderByFixtureMatchDateDesc(Integer playerId);

    long countByFixtureIdAndClubId(Integer fixtureId, Integer clubId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM MatchGoal g WHERE g.fixture.id = :fixtureId")
    int deleteByFixture(@Param("fixtureId") Integer fixtureId);

    @Query("SELECT g FROM MatchGoal g JOIN FETCH g.scorer LEFT JOIN FETCH g.assistPlayer JOIN FETCH g.club "
            + "WHERE g.fixture.id = :fixtureId ORDER BY g.minute, g.id")
    List<MatchGoal> findFullByFixture(@Param("fixtureId") Integer fixtureId);
}
