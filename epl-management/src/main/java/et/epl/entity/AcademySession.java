package et.epl.entity;

import et.epl.entity.enums.AcademySessionType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Stage 17A: a training or match session of an academy team. Match: opponent and score (public youth results). */
@Entity
@Table(name = "academy_sessions")
@Getter
@Setter
@NoArgsConstructor
public class AcademySession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "team_id", nullable = false, updatable = false)
    private AcademyTeam team;

    @Column(name = "session_date", nullable = false, updatable = false)
    private LocalDate sessionDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false)
    private AcademySessionType type;

    @Column(name = "opponent", length = 120)
    private String opponent;

    @Column(name = "score", length = 10)
    private String score;
}
