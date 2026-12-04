package et.epl.entity.view;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import org.hibernate.annotations.Immutable;

/**
 * READ-ONLY: MySQL view v_top_scorers (created by migration_v2.sql).
 * One line of the top scorers table. position 1 = top scorer of that season.
 * id = "playerId-clubId-season".
 * {@code @Immutable} and the read-only repository make sure nothing is ever written to it.
 */
@Entity
@Immutable
@Table(name = "v_top_scorers")
@Getter
public class TopScorer {

    @Id
    @Column(name = "id")
    private String id;

    @Column(name = "season")
    private String season;

    @Column(name = "player_id")
    private Integer playerId;

    @Column(name = "player_name")
    private String playerName;

    @Column(name = "club_id")
    private Integer clubId;

    @Column(name = "club_name")
    private String clubName;

    @Column(name = "goals")
    private Long goals;

    @Column(name = "assists")
    private Long assists;

    @Column(name = "appearances")
    private Long appearances;

    @Column(name = "position")
    private Long position;

    protected TopScorer() {
        // for JPA only
    }
}
