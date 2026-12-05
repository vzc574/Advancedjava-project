package et.epl.entity.enums;

/**
 * MySQL ENUM column users.role.
 * Mapped with @Enumerated(EnumType.STRING): the names below are exactly the database values.
 */
public enum Role {
    PLAYER, MANAGER, DIRECTOR, ADMIN, GOVERNMENT,
    /** Stage 15A: gate staff of a club, scans tickets at the stadium entrance (page gate/scan). */
    GATE,
    /** Stage 16A: match official (portal referee/dashboard); created on admin/referees only. */
    REFEREE,
    /** Stage 16B: club doctor / physiotherapist (portal medical/dashboard), own club only. */
    MEDICAL,
    /** Stage 17A: academy coach / academy manager (portal academy/dashboard), own club only. */
    ACADEMY
}
