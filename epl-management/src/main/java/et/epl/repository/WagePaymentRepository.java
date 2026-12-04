package et.epl.repository;

import et.epl.entity.WagePayment;
import et.epl.entity.enums.WageStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface WagePaymentRepository extends JpaRepository<WagePayment, Integer> {

    List<WagePayment> findByContractIdOrderByMonthDesc(Integer contractId);

    // player payments page (with the contract and club loaded)
    @Query("SELECT w FROM WagePayment w JOIN FETCH w.contract c JOIN FETCH c.club "
            + "WHERE c.player.id = :playerId ORDER BY w.month DESC")
    List<WagePayment> findByContractPlayerIdOrderByMonthDesc(@Param("playerId") Integer playerId);

    // player dashboard: the last 5 months
    List<WagePayment> findTop5ByContractPlayerIdOrderByMonthDesc(Integer playerId);

    // unpaid / late wages for the alerts
    List<WagePayment> findByStatusIn(List<WageStatus> statuses);

    List<WagePayment> findByContractClubIdAndStatusIn(Integer clubId, List<WageStatus> statuses);

    // director/wages: one month of one club, with contract and player loaded
    @Query("SELECT w FROM WagePayment w JOIN FETCH w.contract c JOIN FETCH c.player p "
            + "WHERE c.club.id = :clubId AND w.month = :month ORDER BY p.lastName, p.firstName")
    List<WagePayment> findMonthForClub(@Param("clubId") Integer clubId, @Param("month") LocalDate month);

    /**
     * Payroll: creates the UNPAID row unless (contract_id, month) already exists.
     * INSERT IGNORE skips the duplicate thanks to UNIQUE(contract_id, month) - also when two
     * runs happen at the same moment. Returns 1 if a row was created, 0 if it already existed.
     */
    @Modifying
    @Query(value = "INSERT IGNORE INTO wage_payments (contract_id, month, amount_due, amount_paid, status) "
            + "VALUES (:contractId, :month, :amountDue, 0, 'UNPAID')", nativeQuery = true)
    int insertIfMissing(@Param("contractId") Integer contractId, @Param("month") LocalDate month,
                        @Param("amountDue") BigDecimal amountDue);

    /** Total owed and months unpaid for one player, from the view v_unpaid_wages. */
    @Query(value = "SELECT CAST(COALESCE(SUM(amount_owed), 0) AS DECIMAL(14,2)) AS amountOwed, "
            + "CAST(COALESCE(SUM(months_unpaid), 0) AS SIGNED) AS monthsUnpaid "
            + "FROM v_unpaid_wages WHERE player_id = :playerId", nativeQuery = true)
    UnpaidWagesSummary unpaidSummary(@Param("playerId") Integer playerId);

    /** Result of {@link #unpaidSummary}. */
    interface UnpaidWagesSummary {
        BigDecimal getAmountOwed();

        Long getMonthsUnpaid();
    }

    /** Not fully paid wage rows of months before :before, with contract, player and club (daily WageOverdueEvent). */
    @Query("SELECT w FROM WagePayment w JOIN FETCH w.contract c JOIN FETCH c.player JOIN FETCH c.club "
            + "WHERE w.status IN :statuses AND w.month < :before")
    List<WagePayment> findOpenBefore(@Param("statuses") java.util.Collection<WageStatus> statuses, @Param("before") LocalDate before);
}
