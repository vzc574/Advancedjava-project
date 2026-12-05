package et.epl.repository;

import et.epl.entity.MatchReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface MatchReportRepository extends JpaRepository<MatchReport, Integer> {

    @Query("SELECT DISTINCT m FROM MatchReport m JOIN FETCH m.referee r JOIN FETCH r.user "
            + "LEFT JOIN FETCH m.cards c LEFT JOIN FETCH c.player WHERE m.fixture.id = :fixtureId")
    Optional<MatchReport> findFull(@Param("fixtureId") Integer fixtureId);

    boolean existsByFixtureId(Integer fixtureId);
}
