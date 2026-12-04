package et.epl.repository;

import et.epl.entity.Trip;
import et.epl.entity.User;
import et.epl.entity.enums.TripStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface TripRepository extends JpaRepository<Trip, Integer> {

    List<Trip> findByClubIdOrderByDepartureDateDesc(Integer clubId);

    List<Trip> findByClubIdAndStatus(Integer clubId, TripStatus status);

    long countByClubIdAndStatus(Integer clubId, TripStatus status);

    /** manager/travel list: status and period optional (null = all). */
    @Query("SELECT t FROM Trip t JOIN FETCH t.requestedBy LEFT JOIN FETCH t.fixture WHERE t.club.id = :clubId "
            + "AND (:status IS NULL OR t.status = :status) "
            + "AND (:fromDate IS NULL OR t.departureDate >= :fromDate) AND (:toDate IS NULL OR t.departureDate < :toDate) "
            + "ORDER BY t.departureDate DESC, t.id DESC")
    List<Trip> search(@Param("clubId") Integer clubId, @Param("status") TripStatus status,
                      @Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate);

    /** PENDING -> APPROVED / REJECTED, only while PENDING and never by the requester (also a CHECK in MySQL). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Trip t SET t.status = :newStatus, t.approvedBy = :director, t.rejectionReason = :reason "
            + "WHERE t.id = :id AND t.status = :expected AND t.requestedBy <> :director")
    int decide(@Param("id") Integer id, @Param("expected") TripStatus expected, @Param("newStatus") TripStatus newStatus,
               @Param("director") User director, @Param("reason") String reason);

    /** APPROVED -> COMPLETED with the actual total. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Trip t SET t.status = :completed, t.actualTotal = :actual, t.completionNote = :note "
            + "WHERE t.id = :id AND t.status = :expected")
    int complete(@Param("id") Integer id, @Param("expected") TripStatus expected, @Param("completed") TripStatus completed,
                 @Param("actual") BigDecimal actual, @Param("note") String note);

    /** Director dashboard: completed trips of the season whose actual total is more than (100 + pct)% of the plan. */
    @Query("SELECT COUNT(t) FROM Trip t WHERE t.club.id = :clubId AND t.status = :completed AND t.actualTotal IS NOT NULL "
            + "AND t.plannedTotal IS NOT NULL AND t.actualTotal * 100 > t.plannedTotal * (100 + :pct) "
            + "AND t.departureDate >= :fromDate AND t.departureDate < :toDate")
    long countOverBudget(@Param("clubId") Integer clubId, @Param("completed") TripStatus completed, @Param("pct") int pct,
                         @Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate);
}
