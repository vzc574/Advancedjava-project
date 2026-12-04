package et.epl.dto;

import et.epl.entity.enums.AuditAction;

import java.time.LocalDateTime;

/** One audit log entry for a dashboard list. */
public record AuditRow(
        LocalDateTime time,
        String userName,
        AuditAction action,
        String tableName,
        Integer recordId,
        String newValue) {
}
