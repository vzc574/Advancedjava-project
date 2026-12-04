package et.epl.dto;

import et.epl.entity.enums.AuditAction;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/** Filters of admin/audit-log (GET parameters). Every field is optional. */
@Getter
@Setter
@NoArgsConstructor
public class AuditFilter {

    private Integer userId;

    private AuditAction action;

    private String tableName;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate from;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate to;
}
