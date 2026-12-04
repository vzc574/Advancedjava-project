package et.epl.entity.enums;

/**
 * MySQL ENUM column players.status.
 * Mapped with @Enumerated(EnumType.STRING): the names below are exactly the database values.
 */
public enum PlayerStatus {
    PENDING, ACTIVE, INJURED, SUSPENDED, REJECTED, RELEASED
}
