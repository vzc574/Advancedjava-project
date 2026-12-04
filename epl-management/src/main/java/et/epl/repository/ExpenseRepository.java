package et.epl.repository;

import et.epl.entity.Expense;
import et.epl.entity.User;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.ExpenseStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface ExpenseRepository extends JpaRepository<Expense, Integer> {

    List<Expense> findByClubIdOrderByRequestDateDesc(Integer clubId);

    // pending approvals
    List<Expense> findByClubIdAndStatus(Integer clubId, ExpenseStatus status);

    // dashboard card
    long countByClubIdAndStatus(Integer clubId, ExpenseStatus status);

    @Query("SELECT COALESCE(SUM(e.amount), 0) FROM Expense e WHERE e.club.id = :clubId AND e.status IN :statuses")
    BigDecimal sumByClubIdAndStatusIn(@Param("clubId") Integer clubId, @Param("statuses") List<ExpenseStatus> statuses);

    /** Approved + paid spending per category in a period: rows [category, total]. */
    @Query("SELECT e.category, COALESCE(SUM(e.amount), 0) FROM Expense e WHERE e.club.id = :clubId "
            + "AND e.status IN :statuses AND e.requestDate >= :from AND e.requestDate < :to GROUP BY e.category")
    List<Object[]> sumByCategory(@Param("clubId") Integer clubId, @Param("statuses") List<ExpenseStatus> statuses,
                                 @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Nutrition: has this week's food budget already been requested (not rejected)? */
    boolean existsByClubIdAndCategoryAndDescriptionStartingWithAndStatusNot(Integer clubId, ExpenseCategory category,
                                                                            String descriptionStart, ExpenseStatus status);

    /** Inventory IN: the paid EQUIPMENT expenses of the club, newest first. */
    List<Expense> findTop20ByClubIdAndCategoryAndStatusOrderByPaidDateDescIdDesc(Integer clubId, ExpenseCategory category,
                                                                                 ExpenseStatus status);

    // director/expenses: one tab, with requester and approver loaded
    @Query("SELECT e FROM Expense e JOIN FETCH e.requestedBy LEFT JOIN FETCH e.approvedBy "
            + "WHERE e.club.id = :clubId AND e.status = :status ORDER BY e.requestDate DESC, e.id DESC")
    List<Expense> findTab(@Param("clubId") Integer clubId, @Param("status") ExpenseStatus status);

    // manager/expense-requests: my own requests
    @Query("SELECT e FROM Expense e LEFT JOIN FETCH e.approvedBy "
            + "WHERE e.requestedBy.id = :userId ORDER BY e.requestDate DESC, e.id DESC")
    List<Expense> findMyRequests(@Param("userId") Integer userId);

    /** Budget check: approved + paid spending of one category in a period (a season). */
    @Query("SELECT COALESCE(SUM(e.amount), 0) FROM Expense e WHERE e.club.id = :clubId AND e.category = :category "
            + "AND e.status IN :statuses AND e.requestDate >= :from AND e.requestDate < :to")
    BigDecimal sumForBudget(@Param("clubId") Integer clubId, @Param("category") ExpenseCategory category,
                            @Param("statuses") List<ExpenseStatus> statuses,
                            @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    // ------------------------------------------------------------------------------------------
    // Conditional updates: they only change the row if it is still in the expected status
    // (WHERE ... AND e.status = :expected). If two directors click at the same time, the second
    // update changes 0 rows and the service reports it. Each returns the number of changed rows.
    // ------------------------------------------------------------------------------------------

    /** PENDING -> APPROVED or REJECTED. Never by the requester (also a CHECK constraint in MySQL). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Expense e SET e.status = :newStatus, e.approvedBy = :decidedBy, e.decisionDate = :now, "
            + "e.rejectionReason = :reason "
            + "WHERE e.id = :id AND e.status = :expected AND e.requestedBy <> :decidedBy")
    int decide(@Param("id") Integer id, @Param("expected") ExpenseStatus expected,
               @Param("newStatus") ExpenseStatus newStatus, @Param("decidedBy") User decidedBy,
               @Param("now") LocalDateTime now, @Param("reason") String reason);

    /** APPROVED -> PAID. A new receipt (if given) replaces the old key; null keeps the old one. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Expense e SET e.status = :paid, e.paymentReference = :reference, e.paidDate = :paidDate, "
            + "e.receiptUrl = COALESCE(:receiptUrl, e.receiptUrl) "
            + "WHERE e.id = :id AND e.status = :expected")
    int markPaid(@Param("id") Integer id, @Param("expected") ExpenseStatus expected, @Param("paid") ExpenseStatus paid,
                 @Param("reference") String reference, @Param("paidDate") LocalDate paidDate,
                 @Param("receiptUrl") String receiptUrl);

    /** Approved + paid spending per club and category in a period: rows [clubId, category, total] (all clubs, one query). */
    @Query("SELECT e.club.id, e.category, COALESCE(SUM(e.amount), 0) FROM Expense e WHERE e.status IN :statuses "
            + "AND e.requestDate >= :from AND e.requestDate < :to GROUP BY e.club.id, e.category")
    List<Object[]> sumByClubAndCategory(@Param("statuses") List<ExpenseStatus> statuses,
                                        @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
