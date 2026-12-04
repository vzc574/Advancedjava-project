package et.epl.entity;

import et.epl.entity.enums.AwardType;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * An individual award. month (1-12) is set only for PLAYER_OF_THE_MONTH.
 * club = the player's club when he got the award.
 * Table: player_awards
 */
@Entity
@Table(name = "player_awards")
@Getter
@Setter
@NoArgsConstructor
public class PlayerAward {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false)
    private Player player;

    @Enumerated(EnumType.STRING)
    @Column(name = "award", nullable = false)
    private AwardType award;

    @Column(name = "season", nullable = false, length = 9)
    private String season;

    @Column(name = "month", columnDefinition = "TINYINT")
    private Integer month;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "given_by", nullable = false)
    private User givenBy;
}
