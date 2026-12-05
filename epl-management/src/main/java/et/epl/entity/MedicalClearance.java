package et.epl.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.time.LocalDate;

/**
 * Stage 16B: a medical clearance. Linked to an injury / illness / surgery = return to play (player ACTIVE again);
 * linked to a CHECKUP = the pre-season checkup. Insert only.
 */
@Entity
@Table(name = "medical_clearances")
@Immutable
@Getter
@Setter
@NoArgsConstructor
public class MedicalClearance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false)
    private Player player;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "record_id")
    private MedicalRecord record;

    @Column(name = "cleared", nullable = false)
    private Boolean cleared;

    @Column(name = "clearance_date", nullable = false)
    private LocalDate clearanceDate;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cleared_by", nullable = false)
    private User clearedBy;

    @Column(name = "note", length = 255)
    private String note;
}
