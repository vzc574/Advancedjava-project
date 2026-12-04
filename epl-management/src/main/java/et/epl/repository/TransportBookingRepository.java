package et.epl.repository;

import et.epl.entity.TransportBooking;
import et.epl.entity.enums.BookingStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/** Transport QUOTES of a trip; one is selected. */
public interface TransportBookingRepository extends JpaRepository<TransportBooking, Integer> {

    List<TransportBooking> findByTripId(Integer tripId);

    // quotes of a trip, cheapest first
    List<TransportBooking> findByTripIdOrderByCostAscIdAsc(Integer tripId);

    /** Trip decided: the selected quote -> BOOKED, the others -> CANCELLED (or all CANCELLED when rejected). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE TransportBooking b SET b.status = :status WHERE b.trip.id = :tripId AND b.isSelected = :selected")
    int setStatus(@Param("tripId") Integer tripId, @Param("selected") boolean selected, @Param("status") BookingStatus status);

    /** The trip expense of this booking was paid: BOOKED -> PAID. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE TransportBooking b SET b.status = :paid WHERE b.trip.id = :tripId AND b.isSelected = true AND b.status = :booked")
    int markSelectedPaid(@Param("tripId") Integer tripId, @Param("booked") BookingStatus booked, @Param("paid") BookingStatus paid);
}
