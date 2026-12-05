package et.epl.repository;

import et.epl.entity.RefereeRating;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface RefereeRatingRepository extends JpaRepository<RefereeRating, Integer> {

    @Query("SELECT r FROM RefereeRating r WHERE r.fixture.id = :fixtureId")
    List<RefereeRating> findByFixture(@Param("fixtureId") Integer fixtureId);

    boolean existsByFixtureIdAndRefereeId(Integer fixtureId, Integer refereeId);

    /** Ranking of a season: referee id, number of ratings, average (highest first). */
    @Query("SELECT r.referee.id, COUNT(r), AVG(r.score) FROM RefereeRating r WHERE r.fixture.season = :season "
            + "GROUP BY r.referee.id ORDER BY AVG(r.score) DESC")
    List<Object[]> ranking(@Param("season") String season);

    /** Ratings of one referee per season: season, number, average. */
    @Query("SELECT r.fixture.season, COUNT(r), AVG(r.score) FROM RefereeRating r WHERE r.referee.id = :refereeId "
            + "GROUP BY r.fixture.season ORDER BY r.fixture.season DESC")
    List<Object[]> bySeasonOf(@Param("refereeId") Integer refereeId);
}
