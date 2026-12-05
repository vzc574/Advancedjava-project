package et.epl.entity;

import et.epl.entity.enums.AgeGroup;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Stage 17A: an academy team of a club per age group and season (UNIQUE club, age group, season). */
@Entity
@Table(name = "academy_teams")
@Getter
@Setter
@NoArgsConstructor
public class AcademyTeam {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false, updatable = false)
    private Club club;

    @Enumerated(EnumType.STRING)
    @Column(name = "age_group", nullable = false, updatable = false)
    private AgeGroup ageGroup;

    @Column(name = "season", nullable = false, length = 9, updatable = false)
    private String season;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "head_coach_id")
    private User headCoach;
}
