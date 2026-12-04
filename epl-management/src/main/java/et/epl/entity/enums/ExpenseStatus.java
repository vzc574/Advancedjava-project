package et.epl.entity.enums;

/**
 * MySQL ENUM column expenses.status.
 * Mapped with @Enumerated(EnumType.STRING): the names below are exactly the database values.
 */
public enum ExpenseStatus {
    PENDING, APPROVED, REJECTED, PAID
}
