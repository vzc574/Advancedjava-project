package et.epl.entity.enums;

/**
 * MySQL ENUM column stock_movements.type.
 * Mapped with @Enumerated(EnumType.STRING): the names below are exactly the database values.
 */
public enum MovementType {
    IN, ISSUED, RETURNED, LOST
}
