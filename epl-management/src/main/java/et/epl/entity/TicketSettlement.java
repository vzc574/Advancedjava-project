package et.epl.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * The ticket revenue of a played fixture, settled once (UNIQUE fixture_id). Table: ticket_settlements (Stage 15A)
 * INSERT ONLY for epl_app; net_amount = gross_amount - stadium_share is also a CHECK in MySQL.
 */
@Entity
@Table(name = "ticket_settlements")
@Immutable
@Getter
@Setter
@NoArgsConstructor
public class TicketSettlement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "fixture_id", nullable = false)
    private Fixture fixture;

    @Column(name = "gross_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal grossAmount;

    @Column(name = "stadium_share", nullable = false, precision = 14, scale = 2)
    private BigDecimal stadiumShare;

    @Column(name = "net_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal netAmount;

    @Column(name = "tickets_sold", nullable = false)
    private Integer ticketsSold;

    @Column(name = "tickets_scanned", nullable = false)
    private Integer ticketsScanned;

    /** The TICKETS income (null when nothing was sold). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "income_id")
    private Income income;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "settled_by", nullable = false)
    private User settledBy;

    @Column(name = "settled_at", nullable = false)
    private LocalDateTime settledAt;
}
