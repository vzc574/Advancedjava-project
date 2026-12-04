package et.epl.repository;

import et.epl.entity.PerDiem;
import et.epl.entity.enums.PerDiemStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface PerDiemRepository extends JpaRepository<PerDiem, Integer> {

    List<PerDiem> findByTripId(Integer tripId);

    List<PerDiem> findByUserIdAndStatus(Integer userId, PerDiemStatus status);

    // trip details: travellers with names
    @Query("SELECT p FROM PerDiem p LEFT JOIN FETCH p.player LEFT JOIN FETCH p.user WHERE p.trip.id = :tripId ORDER BY p.id")
    List<PerDiem> findForTrip(@Param("tripId") Integer tripId);

    // player/player-payments: the player's own per diems
    @Query("SELECT p FROM PerDiem p JOIN FETCH p.trip t WHERE p.player.id = :playerId ORDER BY t.departureDate DESC, p.id DESC")
    List<PerDiem> findForPlayer(@Param("playerId") Integer playerId);

    @Query("SELECT COALESCE(SUM(p.dailyAmount * p.days), 0) FROM PerDiem p WHERE p.trip.id = :tripId")
    BigDecimal totalForTrip(@Param("tripId") Integer tripId);

    /** Manager dashboard: unpaid per diems of approved / completed trips of a club: [count, amount]. */
    @Query("SELECT COUNT(p), COALESCE(SUM(p.dailyAmount * p.days), 0) FROM PerDiem p "
            + "WHERE p.trip.club.id = :clubId AND p.status = :unpaid AND p.trip.status IN ('APPROVED', 'COMPLETED')")
    List<Object[]> unpaidForClub(@Param("clubId") Integer clubId, @Param("unpaid") PerDiemStatus unpaid);

    /** UNPAID -> PAID once. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE PerDiem p SET p.status = :paid, p.paidDate = :date WHERE p.id = :id AND p.status = :unpaid")
    int markPaid(@Param("id") Integer id, @Param("unpaid") PerDiemStatus unpaid, @Param("paid") PerDiemStatus paid,
                 @Param("date") LocalDate date);
}
