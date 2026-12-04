package et.epl.entity;

import et.epl.entity.enums.GoalType;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One goal in a match. club = the club the goal COUNTS FOR
 * (for an OWN_GOAL that is the opponent of the scorer's club).
 * Table: match_goals. Corrections: delete the wrong row and insert a new one.
 */
@Entity
@Table(name = "match_goals")
@Getter
@Setter
@NoArgsConstructor
public class MatchGoal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "fixture_id", nullable = false)
    private Fixture fixture;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "scorer_id", nullable = false)
    private Player scorer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assist_player_id")
    private Player assistPlayer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @Column(name = "minute", nullable = false)
    private Integer minute;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false)
    private GoalType type = GoalType.NORMAL;
}
