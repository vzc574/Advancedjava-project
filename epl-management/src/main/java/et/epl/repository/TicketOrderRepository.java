package et.epl.repository;

import et.epl.entity.TicketOrder;
import et.epl.entity.enums.TicketOrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Ticket orders (Stage 15A). Every status change is a conditional UPDATE ("... WHERE status = 'PENDING_PAYMENT'"):
 * when the expiry scheduler and a payment confirmation (or two scheduler runs) meet, exactly one of them wins.
 */
public interface TicketOrderRepository extends JpaRepository<TicketOrder, Integer> {

    @Query("SELECT o FROM TicketOrder o JOIN FETCH o.category JOIN FETCH o.fixture f JOIN FETCH f.homeClub "
            + "JOIN FETCH f.awayClub LEFT JOIN FETCH f.stadium WHERE o.orderCode = :code")
    Optional<TicketOrder> findByCode(@Param("code") String code);

    @Query("SELECT o FROM TicketOrder o JOIN FETCH o.category WHERE o.fixture.id = :fixtureId ORDER BY o.createdAt DESC")
    List<TicketOrder> findByFixture(@Param("fixtureId") Integer fixtureId);

    @Query("SELECT o FROM TicketOrder o JOIN FETCH o.category WHERE o.fixture.id = :fixtureId AND o.status IN :statuses "
            + "ORDER BY o.createdAt")
    List<TicketOrder> findByFixtureAndStatus(@Param("fixtureId") Integer fixtureId,
                                             @Param("statuses") Collection<TicketOrderStatus> statuses);

    /** Seats this phone number already holds for the fixture (waiting for payment or paid): the anti-scalping limit. */
    @Query(value = "SELECT COALESCE(SUM(quantity), 0) FROM ticket_orders WHERE fixture_id = :fixtureId "
            + "AND buyer_phone = :phone AND status IN ('PENDING_PAYMENT', 'PAID')", nativeQuery = true)
    long seatsOfPhone(@Param("fixtureId") Integer fixtureId, @Param("phone") String phone);

    /** Orders whose 15 minutes are over and that are still waiting for payment. */
    @Query(value = "SELECT id FROM ticket_orders WHERE status = 'PENDING_PAYMENT' AND expires_at <= :now ORDER BY id LIMIT 500",
            nativeQuery = true)
    List<Integer> findExpiredIds(@Param("now") LocalDateTime now);

    @Query(value = "SELECT COALESCE(SUM(total), 0) FROM ticket_orders WHERE fixture_id = :fixtureId AND status = 'PAID'",
            nativeQuery = true)
    BigDecimal paidTotal(@Param("fixtureId") Integer fixtureId);

    @Query(value = "SELECT COALESCE(SUM(quantity), 0) FROM ticket_orders WHERE fixture_id = :fixtureId AND status = 'PAID'",
            nativeQuery = true)
    long paidSeats(@Param("fixtureId") Integer fixtureId);

    /** PENDING_PAYMENT -> PAID while the order has not expired. 1 = done, 0 = expired / already paid / cancelled. */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE ticket_orders SET status = 'PAID', paid_at = :now, payment_reference = :reference, "
            + "payment_method = :method, confirmed_by = :confirmedBy "
            + "WHERE id = :id AND status = 'PENDING_PAYMENT' AND expires_at > :now", nativeQuery = true)
    int markPaid(@Param("id") Integer id, @Param("now") LocalDateTime now, @Param("reference") String reference,
                 @Param("method") String method, @Param("confirmedBy") Integer confirmedBy);

    /** PENDING_PAYMENT -> EXPIRED once the time is over. Running it twice changes nothing the second time. */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE ticket_orders SET status = 'EXPIRED' WHERE id = :id AND status = 'PENDING_PAYMENT' "
            + "AND expires_at <= :now", nativeQuery = true)
    int markExpired(@Param("id") Integer id, @Param("now") LocalDateTime now);

    /** from -> to (CANCELLED or REFUNDED when a fixture is postponed). */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE ticket_orders SET status = :to WHERE id = :id AND status = :from", nativeQuery = true)
    int changeStatus(@Param("id") Integer id, @Param("from") String from, @Param("to") String to);
}
