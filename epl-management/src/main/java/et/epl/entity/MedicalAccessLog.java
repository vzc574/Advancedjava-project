package et.epl.entity;

import et.epl.entity.enums.MedicalAccessAction;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.time.LocalDateTime;

/** Stage 16B: who viewed / created / updated / downloaded a player's medical data. INSERT ONLY (separate from audit_log). */
@Entity
@Table(name = "medical_access_log")
@Immutable
@Getter
@Setter
@NoArgsConstructor
public class MedicalAccessLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false)
    private Player player;

    @Column(name = "record_id")
    private Integer recordId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false)
    private MedicalAccessAction action;

    @Column(name = "at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime at;
}
