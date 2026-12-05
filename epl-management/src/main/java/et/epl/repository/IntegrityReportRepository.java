package et.epl.repository;

import et.epl.entity.IntegrityReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface IntegrityReportRepository extends JpaRepository<IntegrityReport, Integer> {

    Optional<IntegrityReport> findByTrackingCode(String trackingCode);

    boolean existsByTrackingCode(String trackingCode);

    @Query("SELECT r FROM IntegrityReport r LEFT JOIN FETCH r.fixture f LEFT JOIN FETCH f.homeClub LEFT JOIN FETCH f.awayClub "
            + "ORDER BY r.createdAt DESC")
    List<IntegrityReport> findAllNewestFirst();

    @Query("SELECT r FROM IntegrityReport r LEFT JOIN FETCH r.fixture f LEFT JOIN FETCH f.homeClub LEFT JOIN FETCH f.awayClub "
            + "WHERE r.id = :id")
    Optional<IntegrityReport> findFull(@Param("id") Integer id);

    /** Counts only: category, status, number (government page). */
    @Query("SELECT r.category, r.status, COUNT(r) FROM IntegrityReport r GROUP BY r.category, r.status")
    List<Object[]> countByCategoryAndStatus();
}
