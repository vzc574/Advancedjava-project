package et.epl.entity;

import et.epl.entity.enums.AssignmentRole;
import et.epl.entity.enums.AssignmentStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One official of one fixture (Stage 16A). Table: referee_assignments.
 * Never deleted: a change makes the old row REPLACED (or DECLINED) and adds a new one, so the history stays.
 * Only one ACTIVE row (ASSIGNED / CONFIRMED) per fixture and role (generated column active_role + UNIQUE).
 */
@Entity
@Table(name = "referee_assignments")
@Getter
@Setter
@NoArgsConstructor
public class RefereeAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "fixture_id", nullable = false, updatable = false)
    private Fixture fixture;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "referee_id", nullable = false, updatable = false)
    private Referee referee;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, updatable = false)
    private AssignmentRole role;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private AssignmentStatus status = AssignmentStatus.ASSIGNED;

    @Column(name = "decline_reason", length = 255)
    private String declineReason;

    @Column(name = "fee", nullable = false, precision = 10, scale = 2, updatable = false)
    private BigDecimal fee;

    @Column(name = "fee_paid", nullable = false)
    private Boolean feePaid = Boolean.FALSE;

    @Column(name = "fee_reference", length = 80)
    private String feeReference;

    @Column(name = "fee_paid_at")
    private LocalDateTime feePaidAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assigned_by", nullable = false, updatable = false)
    private User assignedBy;

    @Column(name = "assigned_at", nullable = false, updatable = false)
    private LocalDateTime assignedAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;

    @Column(name = "published", nullable = false)
    private Boolean published = Boolean.FALSE;

    public boolean isActive() {
        return status == AssignmentStatus.ASSIGNED || status == AssignmentStatus.CONFIRMED;
    }
}
