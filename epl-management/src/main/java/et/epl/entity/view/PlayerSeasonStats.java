package et.epl.entity.view;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;

/**
 * READ-ONLY: MySQL view v_player_season_stats (created by migration_v2.sql).
 * Statistics of one player for one club in one season.
 * id = "playerId-clubId-season", e.g. "1-1-2026/27".
 * {@code @Immutable} and the read-only repository make sure nothing is ever written to it.
 */
@Entity
@Immutable
@Table(name = "v_player_season_stats")
@Getter
public class PlayerSeasonStats {

    @Id
    @Column(name = "id")
    private String id;

    @Column(name = "player_id")
    private Integer playerId;

    @Column(name = "player_name")
    private String playerName;

    @Column(name = "club_id")
    private Integer clubId;

    @Column(name = "club_name")
    private String clubName;

    @Column(name = "season")
    private String season;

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

    protected PlayerSeasonStats() {
        // for JPA only
    }
}
