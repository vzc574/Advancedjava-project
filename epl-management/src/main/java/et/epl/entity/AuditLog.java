package et.epl.entity;

import et.epl.entity.enums.AuditAction;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;

import java.time.LocalDateTime;

/**
 * One row of the audit trail. Written only by AuditService.
 * Table: audit_log
 *
 * INSERT ONLY: the epl_app database user cannot UPDATE or DELETE this table.
 * {@code @Immutable} makes Hibernate ignore changes to loaded rows, so it never sends an UPDATE.
 * To correct a mistake, insert a new correcting row.
 */
@Entity
@Table(name = "audit_log")
@Immutable
@Getter
@Setter
@NoArgsConstructor
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false)
    private AuditAction action;

    @Column(name = "table_name", length = 60)
    private String tableName;

    @Column(name = "record_id")
    private Integer recordId;

    @Column(name = "old_value", columnDefinition = "TEXT")
    private String oldValue;

    @Column(name = "new_value", columnDefinition = "TEXT")
    private String newValue;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Generated   // filled in by MySQL (DEFAULT CURRENT_TIMESTAMP) and read back after insert
    @Column(name = "timestamp", insertable = false, updatable = false)
    private LocalDateTime timestamp;
}
