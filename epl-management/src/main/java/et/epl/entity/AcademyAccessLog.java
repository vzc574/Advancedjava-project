package et.epl.entity;

import et.epl.entity.enums.AcademyAccessAction;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.time.LocalDateTime;

/** Stage 17A: who viewed / created / updated / downloaded a youth player's personal record. INSERT ONLY. */
@Entity
@Immutable
@Table(name = "academy_access_log")
@Getter
@Setter
@NoArgsConstructor
public class AcademyAccessLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "academy_player_id", nullable = false)
    private AcademyPlayer player;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false)
    private AcademyAccessAction action;

    @Column(name = "at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime at;
}
