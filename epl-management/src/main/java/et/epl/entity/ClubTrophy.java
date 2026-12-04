package et.epl.entity;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A trophy won by a club in a season. Only one winner per trophy and season (UNIQUE in MySQL).
 * Table: club_trophies
 */
@Entity
@Table(name = "club_trophies")
@Getter
@Setter
@NoArgsConstructor
public class ClubTrophy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trophy_id", nullable = false)
    private Trophy trophy;

    @Column(name = "season", nullable = false, length = 9)
    private String season;
}
