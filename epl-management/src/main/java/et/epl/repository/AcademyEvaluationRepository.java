package et.epl.repository;

import et.epl.entity.AcademyEvaluation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AcademyEvaluationRepository extends JpaRepository<AcademyEvaluation, Integer> {

    @Query("SELECT e FROM AcademyEvaluation e JOIN FETCH e.coach WHERE e.player.id = :playerId ORDER BY e.evalDate, e.id")
    List<AcademyEvaluation> findByPlayer(@Param("playerId") Integer playerId);
}
