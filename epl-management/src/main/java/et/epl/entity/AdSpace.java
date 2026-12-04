package et.epl.entity;

import et.epl.entity.enums.AdLocation;
import et.epl.entity.enums.AdSpaceStatus;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * An advertising space a club can sell.
 * Table: ad_spaces
 */
@Entity
@Table(name = "ad_spaces")
@Getter
@Setter
@NoArgsConstructor
public class AdSpace {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @Enumerated(EnumType.STRING)
    @Column(name = "location", nullable = false)
    private AdLocation location;

    @Column(name = "price", nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(name = "buyer", length = 120)
    private String buyer;

    // ---- added by migration_v5.sql: the current (or last) sale ----
    @Column(name = "sold_price", precision = 12, scale = 2)
    private BigDecimal soldPrice;

    @Column(name = "sold_from")
    private java.time.LocalDate soldFrom;

    @Column(name = "sold_until")
    private java.time.LocalDate soldUntil;

    /** The income row of this sale's payment; null until the buyer has paid (one payment per sale). */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "income_id")
    private Income income;

    /** SOLD but the sale period is over: the space can be sold again. */
    public boolean isExpired(java.time.LocalDate today) {
        return status == AdSpaceStatus.SOLD && soldUntil != null && soldUntil.isBefore(today);
    }

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private AdSpaceStatus status = AdSpaceStatus.AVAILABLE;
}
