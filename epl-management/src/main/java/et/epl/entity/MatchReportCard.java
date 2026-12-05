package et.epl.entity;

import et.epl.entity.enums.CardType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A card in a referee's match report (Stage 16A). Insert only. */
@Entity
@Table(name = "match_report_cards")
@Getter
@Setter
@NoArgsConstructor
public class MatchReportCard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "report_id", nullable = false, updatable = false)
    private MatchReport report;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false, updatable = false)
    private Player player;

    @Column(name = "minute", nullable = false, updatable = false)
    private Integer minute;

    @Enumerated(EnumType.STRING)
    @Column(name = "card_type", nullable = false, updatable = false)
    private CardType cardType;

    @Column(name = "reason", length = 150, updatable = false)
    private String reason;
}
