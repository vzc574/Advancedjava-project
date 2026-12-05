package et.epl.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** A declared conflict of interest: the referee is never assigned to matches of this club (Stage 16A). */
@Entity
@Table(name = "referee_conflicts")
@Getter
@Setter
@NoArgsConstructor
public class RefereeConflict {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "referee_id", nullable = false, updatable = false)
    private Referee referee;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false, updatable = false)
    private Club club;

    @Column(name = "reason", nullable = false, length = 255, updatable = false)
    private String reason;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "declared_by", nullable = false, updatable = false)
    private User declaredBy;

    @Column(name = "declared_at", nullable = false, updatable = false)
    private LocalDateTime declaredAt;
}
