package et.epl.entity;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A bid in a transfer auction. "Higher than the current highest bid" is checked in the service layer.
 * Table: bids
 *
 * INSERT ONLY: the epl_app database user cannot UPDATE or DELETE this table.
 * {@code @Immutable} makes Hibernate ignore changes to loaded rows, so it never sends an UPDATE.
 * To correct a mistake, insert a new correcting row.
 */
@Entity
@Table(name = "bids")
@Immutable
@Getter
@Setter
@NoArgsConstructor
public class Bid {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "listing_id", nullable = false)
    private TransferListing listing;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bidding_club_id", nullable = false)
    private Club biddingClub;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "placed_by", nullable = false)
    private User placedBy;

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Generated   // filled in by MySQL (DEFAULT CURRENT_TIMESTAMP) and read back after insert
    @Column(name = "bid_time", insertable = false, updatable = false)
    private LocalDateTime bidTime;
}
