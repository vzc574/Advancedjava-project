package et.epl.entity;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.Generated;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One player's statistics in one match.
 * Table: player_match_stats
 *
 * After the INSERT only adjustedRating and adjustmentReason may change: every other column is
 * updatable = false, and the epl_app database user only has UPDATE on those two columns.
 * {@code @DynamicUpdate} makes Hibernate send only the changed columns.
 * calculatedRating comes from et.epl.service.RatingCalculator (null if he played less than 20 minutes).
 */
@Entity
@Table(name = "player_match_stats")
@DynamicUpdate
@Getter
@Setter
@NoArgsConstructor
public class PlayerMatchStat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "fixture_id", nullable = false, updatable = false)
    private Fixture fixture;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false, updatable = false)
    private Player player;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false, updatable = false)
    private Club club;

    @Column(name = "started", nullable = false, updatable = false)
    private Boolean started = Boolean.FALSE;

    @Column(name = "minutes_played", nullable = false, updatable = false)
    private Integer minutesPlayed = 0;

    @Column(name = "goals", nullable = false, updatable = false)
    private Integer goals = 0;

    @Column(name = "assists", nullable = false, updatable = false)
    private Integer assists = 0;

    @Column(name = "shots_on_target", nullable = false, updatable = false)
    private Integer shotsOnTarget = 0;

    @Column(name = "saves", nullable = false, updatable = false)
    private Integer saves = 0;

    @Column(name = "own_goals", nullable = false, updatable = false)
    private Integer ownGoals = 0;

    @Column(name = "yellow_cards", nullable = false, updatable = false)
    private Integer yellowCards = 0;

    @Column(name = "red_card", nullable = false, updatable = false)
    private Boolean redCard = Boolean.FALSE;

    @Column(name = "clean_sheet", nullable = false, updatable = false)
    private Boolean cleanSheet = Boolean.FALSE;

    @Column(name = "calculated_rating", precision = 3, scale = 1, updatable = false)
    private BigDecimal calculatedRating;

    // the only two columns that may be changed after the insert
    @Column(name = "adjusted_rating", precision = 3, scale = 1)
    private BigDecimal adjustedRating;

    @Column(name = "adjustment_reason", length = 255)
    private String adjustmentReason;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "entered_by", nullable = false, updatable = false)
    private User enteredBy;

    @Generated   // filled in by MySQL (DEFAULT CURRENT_TIMESTAMP) and read back after insert
    @Column(name = "entered_at", insertable = false, updatable = false)
    private LocalDateTime enteredAt;

    /** The rating used in every report: the league's adjustment if there is one, else the calculated one. */
    public BigDecimal getFinalRating() {
        return adjustedRating != null ? adjustedRating : calculatedRating;
    }
}
