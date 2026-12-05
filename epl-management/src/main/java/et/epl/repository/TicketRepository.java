package et.epl.repository;

import et.epl.entity.Ticket;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** Tickets (Stage 15A). VALID -> USED only with {@link #markUsed}: a ticket can never enter twice, even at two gates. */
public interface TicketRepository extends JpaRepository<Ticket, Integer> {

    @Query("SELECT t FROM Ticket t JOIN FETCH t.category JOIN FETCH t.order o JOIN FETCH o.fixture f "
            + "JOIN FETCH f.homeClub JOIN FETCH f.awayClub WHERE t.ticketCode = :code")
    Optional<Ticket> findByCode(@Param("code") String code);

    @Query("SELECT t FROM Ticket t JOIN FETCH t.category WHERE t.order.id = :orderId ORDER BY t.id")
    List<Ticket> findByOrder(@Param("orderId") Integer orderId);

    /** 1 = this scan let the ticket in; 0 = it was not VALID any more (used at another gate a moment ago, cancelled). */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE tickets SET status = 'USED', scanned_at = :now, scanned_by = :userId, gate = :gate "
            + "WHERE id = :id AND status = 'VALID'", nativeQuery = true)
    int markUsed(@Param("id") Integer id, @Param("now") LocalDateTime now, @Param("userId") Integer userId,
                 @Param("gate") String gate);

    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE tickets SET status = 'CANCELLED' WHERE order_id = :orderId AND status = 'VALID'", nativeQuery = true)
    int cancelOrder(@Param("orderId") Integer orderId);

    @Query(value = "SELECT COUNT(*) FROM tickets t JOIN ticket_orders o ON o.id = t.order_id "
            + "WHERE o.fixture_id = :fixtureId AND t.status = 'USED'", nativeQuery = true)
    long scannedCount(@Param("fixtureId") Integer fixtureId);

    @Query(value = "SELECT COUNT(*) FROM tickets t JOIN ticket_orders o ON o.id = t.order_id "
            + "WHERE o.fixture_id = :fixtureId AND t.status = 'USED' AND t.category_id = :categoryId", nativeQuery = true)
    long scannedCount(@Param("fixtureId") Integer fixtureId, @Param("categoryId") Integer categoryId);

    /**
     * status, scanned_at, gate as stored NOW: a locking read (FOR SHARE) sees a scan another gate committed a moment ago,
     * which a plain SELECT inside this REPEATABLE READ transaction would not.
     */
    @Query(value = "SELECT status, scanned_at, gate FROM tickets WHERE id = :id FOR SHARE", nativeQuery = true)
    List<Object[]> currentState(@Param("id") Integer id);
}
