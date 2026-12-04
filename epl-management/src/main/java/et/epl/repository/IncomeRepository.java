package et.epl.repository;

import et.epl.entity.Income;
import et.epl.entity.enums.IncomeSource;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * incomes is INSERT ONLY. Use save() with a NEW entity only.
 * Never call delete...() here: the database refuses it (no DELETE permission for epl_app).
 * A mistake is corrected by saving a REVERSAL row (see IncomeService.reverse).
 */
public interface IncomeRepository extends JpaRepository<Income, Integer> {

    List<Income> findByClubIdOrderByDateDesc(Integer clubId);

    // reports
    List<Income> findByClubIdAndDateBetween(Integer clubId, LocalDate from, LocalDate to);

    /** Net income of a club: normal rows minus reversals. */
    @Query("SELECT COALESCE(SUM(CASE WHEN i.isReversal = true THEN -i.amount ELSE i.amount END), 0) "
            + "FROM Income i WHERE i.club.id = :clubId")
    BigDecimal sumByClubId(@Param("clubId") Integer clubId);

    // director/income: every filter is optional (null = no filter)
    @Query("SELECT i FROM Income i JOIN FETCH i.recordedBy LEFT JOIN FETCH i.reversesIncome "
            + "WHERE i.club.id = :clubId "
            + "AND (:source IS NULL OR i.source = :source) "
            + "AND (:fromDate IS NULL OR i.date >= :fromDate) "
            + "AND (:toDate IS NULL OR i.date <= :toDate) "
            + "ORDER BY i.date DESC, i.id DESC")
    List<Income> search(@Param("clubId") Integer clubId, @Param("source") IncomeSource source,
                        @Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate);

    /** Net income (reversals as minus) of a club in a period. */
    @Query("SELECT COALESCE(SUM(CASE WHEN i.isReversal = true THEN -i.amount ELSE i.amount END), 0) "
            + "FROM Income i WHERE i.club.id = :clubId AND i.date >= :from AND i.date < :to")
    BigDecimal netForPeriod(@Param("clubId") Integer clubId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** TV income of a club in a period (director TV tab). */
    @Query("SELECT i FROM Income i WHERE i.club.id = :clubId AND i.source = :source AND i.date >= :from AND i.date < :to "
            + "ORDER BY i.date DESC, i.id DESC")
    List<Income> findBySourceForPeriod(@Param("clubId") Integer clubId, @Param("source") IncomeSource source,
                                       @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Ids of the incomes of a club that have been reversed (to show them crossed out). */
    @Query("SELECT i.reversesIncome.id FROM Income i WHERE i.club.id = :clubId AND i.reversesIncome IS NOT NULL")
    Set<Integer> findReversedIds(@Param("clubId") Integer clubId);

    boolean existsByReversesIncomeId(Integer incomeId);
}
