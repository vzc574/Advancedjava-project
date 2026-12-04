package et.epl.entity;

import et.epl.entity.enums.TrophyType;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A competition prize, e.g. "Ethiopian Premier League".
 * Table: trophies
 */
@Entity
@Table(name = "trophies")
@Getter
@Setter
@NoArgsConstructor
public class Trophy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "name", nullable = false, unique = true, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false)
    private TrophyType type;

    @Column(name = "description", length = 255)
    private String description;
}
