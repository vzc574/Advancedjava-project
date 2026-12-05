package et.epl.entity.enums;

/**
 * MySQL ENUM column audit_log.action.
 * Mapped with @Enumerated(EnumType.STRING): the names below are exactly the database values.
 */
public enum AuditAction {
    CREATE, UPDATE, DELETE, APPROVE, REJECT, LOGIN, LOGOUT, EXPORT, PASSWORD_RESET,
    /** Stage 16A: an admin opened a confidential record (integrity report, its evidence). */
    VIEW
}
