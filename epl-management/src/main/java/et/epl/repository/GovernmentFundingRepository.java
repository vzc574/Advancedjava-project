package et.epl.repository;

import et.epl.entity.GovernmentFunding;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

/**
 * government_funding is INSERT ONLY. Use save() with a NEW entity only.
 * Never call delete...() here: the database refuses it (no DELETE permission for epl_app).
 */
public interface GovernmentFundingRepository extends JpaRepository<GovernmentFunding, Integer> {

    List<GovernmentFunding> findByClubIdOrderByDateDesc(Integer clubId);

    List<GovernmentFunding> findByBudgetYear(String budgetYear);

    @Query("SELECT COALESCE(SUM(g.amount), 0) FROM GovernmentFunding g WHERE g.club.id = :clubId")
    BigDecimal sumByClubId(@Param("clubId") Integer clubId);

    @Query("SELECT COALESCE(SUM(g.amount), 0) FROM GovernmentFunding g WHERE g.club.id = :clubId AND g.budgetYear = :year")
    BigDecimal sumByClubIdAndBudgetYear(@Param("clubId") Integer clubId, @Param("year") String budgetYear);

    // ===================================================================== Stage 11

    /** government/funding history: both filters optional. */
    @Query("SELECT g FROM GovernmentFunding g JOIN FETCH g.club JOIN FETCH g.recordedBy LEFT JOIN FETCH g.correctsFunding "
            + "WHERE (:clubId IS NULL OR g.club.id = :clubId) AND (:year IS NULL OR g.budgetYear = :year) "
            + "ORDER BY g.date DESC, g.id DESC")
    List<GovernmentFunding> search(@Param("clubId") Integer clubId, @Param("year") String budgetYear);

    /** The original row plus all its corrections (never below 0). */
    @Query("SELECT COALESCE(SUM(g.amount), 0) FROM GovernmentFunding g WHERE g.correctsFunding.id = :id")
    BigDecimal sumCorrectionsOf(@Param("id") Integer fundingId);

    @Query("SELECT DISTINCT g.budgetYear FROM GovernmentFunding g ORDER BY g.budgetYear DESC")
    List<String> findBudgetYears();
}
