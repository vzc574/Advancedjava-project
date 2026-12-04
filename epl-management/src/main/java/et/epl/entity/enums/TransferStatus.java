package et.epl.entity.enums;

/**
 * MySQL ENUM column transfers.status.
 * Mapped with @Enumerated(EnumType.STRING): the names below are exactly the database values.
 */
public enum TransferStatus {
    AWAITING_SELLER, AWAITING_PLAYER, PENDING, APPROVED, REJECTED, CANCELLED;

    /** Still in progress (not finished one way or the other). */
    public boolean isOpen() {
        return this == AWAITING_SELLER || this == AWAITING_PLAYER || this == PENDING;
    }
}
