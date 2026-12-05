package et.epl.entity;

import org.hibernate.annotations.Immutable;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Stage 17A: a coach evaluation (1-10 per area). Insert only. */
@Entity
@Immutable
@Table(name = "academy_evaluations")
@Getter
@Setter
@NoArgsConstructor
public class AcademyEvaluation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "academy_player_id", nullable = false)
    private AcademyPlayer player;

    @Column(name = "eval_date", nullable = false)
    private LocalDate evalDate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "coach_id", nullable = false)
    private User coach;

    @Column(name = "technical", nullable = false, columnDefinition = "TINYINT")
    private Integer technical;

    @Column(name = "tactical", nullable = false, columnDefinition = "TINYINT")
    private Integer tactical;

    @Column(name = "physical", nullable = false, columnDefinition = "TINYINT")
    private Integer physical;

    @Column(name = "mental", nullable = false, columnDefinition = "TINYINT")
    private Integer mental;

    @Column(name = "notes", length = 500)
    private String notes;

    /** Average of the four areas, one decimal. */
    public java.math.BigDecimal average() {
        return java.math.BigDecimal.valueOf(technical + tactical + physical + mental)
                .divide(java.math.BigDecimal.valueOf(4), 1, java.math.RoundingMode.HALF_UP);
    }
}
