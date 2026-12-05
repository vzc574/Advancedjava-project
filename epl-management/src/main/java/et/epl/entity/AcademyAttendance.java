package et.epl.entity;


import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Stage 17A: present / absent of one youth player at one session (UNIQUE session, player). */
@Entity
@Table(name = "academy_attendance")
@Getter
@Setter
@NoArgsConstructor
public class AcademyAttendance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false, updatable = false)
    private AcademySession session;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "academy_player_id", nullable = false, updatable = false)
    private AcademyPlayer player;

    @Column(name = "present", nullable = false)
    private boolean present;
}
