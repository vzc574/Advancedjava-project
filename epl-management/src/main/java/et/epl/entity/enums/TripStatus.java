package et.epl.entity.enums;

/**
 * MySQL ENUM column trips.status.
 * Mapped with @Enumerated(EnumType.STRING): the names below are exactly the database values.
 */
public enum TripStatus {
    PENDING, APPROVED, REJECTED, COMPLETED
}
