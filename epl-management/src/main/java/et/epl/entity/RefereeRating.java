package et.epl.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** The league's rating of one referee in one match, 1.0 - 10.0 (Stage 16A). INSERT ONLY. */
@Entity
@Table(name = "referee_ratings")
@Immutable
@Getter
@Setter
@NoArgsConstructor
public class RefereeRating {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "fixture_id", nullable = false)
    private Fixture fixture;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "referee_id", nullable = false)
    private Referee referee;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "rated_by", nullable = false)
    private User ratedBy;

    @Column(name = "score", nullable = false, precision = 3, scale = 1)
    private BigDecimal score;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "rated_at", nullable = false)
    private LocalDateTime ratedAt;
}
