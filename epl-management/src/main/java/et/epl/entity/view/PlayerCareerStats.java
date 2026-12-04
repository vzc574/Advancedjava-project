package et.epl.entity.view;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;

/**
 * READ-ONLY: MySQL view v_player_career_stats (created by migration_v2.sql).
 * Statistics of one player over all seasons and clubs. id = the player id.
 * {@code @Immutable} and the read-only repository make sure nothing is ever written to it.
 */
@Entity
@Immutable
@Table(name = "v_player_career_stats")
@Getter
public class PlayerCareerStats {

    @Id
    @Column(name = "id")
    private Integer id;

    @Column(name = "player_name")
    private String playerName;

    @Column(name = "seasons")
    private Long seasons;

    @Column(name = "clubs")
    private Long clubs;

    @Column(name = "appearances")
    private Long appearances;

    @Column(name = "starts")
    private Long starts;

    @Column(name = "minutes")
    private Long minutes;

    @Column(name = "goals")
    private Long goals;

    @Column(name = "assists")
    private Long assists;

    @Column(name = "yellow_cards")
    private Long yellowCards;

    @Column(name = "red_cards")
    private Long redCards;

    @Column(name = "clean_sheets")
    private Long cleanSheets;

    @Column(name = "average_rating")
    private BigDecimal averageRating;

    protected PlayerCareerStats() {
        // for JPA only
    }
}
