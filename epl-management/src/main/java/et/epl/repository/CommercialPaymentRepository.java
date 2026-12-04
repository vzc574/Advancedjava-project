package et.epl.repository;

import et.epl.entity.CommercialPayment;
import et.epl.entity.Income;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface CommercialPaymentRepository extends JpaRepository<CommercialPayment, Integer> {

    List<CommercialPayment> findByContractIdOrderByDueDateAsc(Integer contractId);

    // overdue sponsor payments
    List<CommercialPayment> findByReceivedDateIsNullAndDueDateBefore(LocalDate date);

    List<CommercialPayment> findByContractClubIdAndReceivedDateIsNullAndDueDateBefore(Integer clubId, LocalDate date);

    // the payment schedules of several contracts at once
    List<CommercialPayment> findByContractIdInOrderByDueDateAscIdAsc(Collection<Integer> contractIds);

    /**
     * Per contract, calculated by MySQL: [contractId, received total, cancelled total, next due date, overdue count].
     */
    @Query("SELECT p.contract.id, "
            + "COALESCE(SUM(CASE WHEN p.receivedDate IS NOT NULL THEN p.amount ELSE 0 END), 0), "
            + "COALESCE(SUM(CASE WHEN p.receivedDate IS NULL AND p.isCancelled = true THEN p.amount ELSE 0 END), 0), "
            + "MIN(CASE WHEN p.receivedDate IS NULL AND p.isCancelled = false THEN p.dueDate END), "
            + "SUM(CASE WHEN p.receivedDate IS NULL AND p.isCancelled = false AND p.dueDate < :today THEN 1 ELSE 0 END) "
            + "FROM CommercialPayment p WHERE p.contract.id IN :ids GROUP BY p.contract.id")
    List<Object[]> summaries(@Param("ids") Collection<Integer> contractIds, @Param("today") LocalDate today);

    /** Marks a payment received ONCE: only if it is not received and not cancelled yet. Returns changed rows. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE CommercialPayment p SET p.receivedDate = :date, p.reference = :reference, p.income = :income "
            + "WHERE p.id = :id AND p.receivedDate IS NULL AND p.isCancelled = false")
    int markReceived(@Param("id") Integer id, @Param("date") LocalDate date, @Param("reference") String reference,
                     @Param("income") Income income);

    /** Contract ended early: the payments due after the end are no longer expected. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE CommercialPayment p SET p.isCancelled = true "
            + "WHERE p.contract.id = :contractId AND p.receivedDate IS NULL AND p.dueDate > :endedOn")
    int cancelAfter(@Param("contractId") Integer contractId, @Param("endedOn") LocalDate endedOn);

    /** League TV payment shared out: only once, only after it was received. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE CommercialPayment p SET p.distributedAt = :now "
            + "WHERE p.id = :id AND p.distributedAt IS NULL AND p.receivedDate IS NOT NULL")
    int markDistributed(@Param("id") Integer id, @Param("now") LocalDateTime now);
}
