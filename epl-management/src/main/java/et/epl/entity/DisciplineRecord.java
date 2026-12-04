package et.epl.entity;

import et.epl.entity.enums.CardType;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A yellow or red card given to a player in a match.
 * Table: discipline_records
 */
@Entity
@Table(name = "discipline_records")
@Getter
@Setter
@NoArgsConstructor
public class DisciplineRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false)
    private Player player;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "fixture_id", nullable = false)
    private Fixture fixture;

    @Enumerated(EnumType.STRING)
    @Column(name = "card_type")
    private CardType cardType;

    @Column(name = "minute")
    private Integer minute;

    @Column(name = "suspension_matches")
    private Integer suspensionMatches = 0;

    /** Why: "Direct red card", "Second yellow card", "5th yellow card of the season", or the admin's reason. */
    @Column(name = "reason", length = 255)
    private String reason;

    /** true = added by the admin (extra ban or reduction, card_type null). A reduction has negative suspension_matches. */
    @Column(name = "is_manual", nullable = false)
    private Boolean manual = Boolean.FALSE;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "added_by")
    private User addedBy;

    @org.hibernate.annotations.Generated
    @Column(name = "created_at", insertable = false, updatable = false)
    private java.time.LocalDateTime createdAt;
}
