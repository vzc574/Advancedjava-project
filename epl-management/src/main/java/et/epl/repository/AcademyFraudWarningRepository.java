package et.epl.repository;

import et.epl.entity.AcademyFraudWarning;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface AcademyFraudWarningRepository extends JpaRepository<AcademyFraudWarning, Integer> {

    @Query("SELECT w FROM AcademyFraudWarning w JOIN FETCH w.player JOIN FETCH w.club LEFT JOIN FETCH w.reviewedBy "
            + "ORDER BY CASE WHEN w.reviewedAt IS NULL THEN 0 ELSE 1 END, w.createdAt DESC")
    List<AcademyFraudWarning> findAllForAdmin();

    List<AcademyFraudWarning> findByPlayerId(Integer academyPlayerId);
}
