package et.epl.entity.enums;

/**
 * MySQL ENUM column hotel_bookings.status and transport_bookings.status.
 * Mapped with @Enumerated(EnumType.STRING): the names below are exactly the database values.
 */
public enum BookingStatus {
    REQUESTED, BOOKED, PAID, CANCELLED
}
