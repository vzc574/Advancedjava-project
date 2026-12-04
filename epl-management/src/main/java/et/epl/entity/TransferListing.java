package et.epl.entity;

import et.epl.entity.enums.ListingStatus;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A player put up for auction on the transfer market.
 * Table: transfer_listings
 */
@Entity
@Table(name = "transfer_listings")
@Getter
@Setter
@NoArgsConstructor
public class TransferListing {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false)
    private Player player;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "selling_club_id", nullable = false)
    private Club sellingClub;

    @Column(name = "starting_price", nullable = false, precision = 14, scale = 2)
    private BigDecimal startingPrice;

    @Column(name = "min_increment", nullable = false, precision = 12, scale = 2)
    private BigDecimal minIncrement;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalDateTime endTime;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private ListingStatus status = ListingStatus.OPEN;

    @Column(name = "cancelled_reason", length = 255)
    private String cancelledReason;
}
