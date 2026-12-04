package et.epl.entity;

import et.epl.entity.enums.BookingStatus;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * A hotel booking for a trip.
 * Table: hotel_bookings
 */
@Entity
@Table(name = "hotel_bookings")
@Getter
@Setter
@NoArgsConstructor
public class HotelBooking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trip_id", nullable = false)
    private Trip trip;

    @Column(name = "hotel_name", nullable = false, length = 120)
    private String hotelName;

    @Column(name = "nights", nullable = false)
    private Integer nights;

    @Column(name = "rooms", nullable = false)
    private Integer rooms;

    @Column(name = "cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal cost;

    @Column(name = "receipt_no", length = 80)
    private String receiptNo;

    // ---- added by migration_v6.sql: quotes ----
    /** The quote chosen for the trip (one per trip); the others are CANCELLED when the trip is approved. */
    @Column(name = "is_selected", nullable = false)
    private Boolean isSelected = Boolean.FALSE;

    @Column(name = "quote_note", length = 255)
    private String quoteNote;

    /** What it really cost (entered when the trip is completed). */
    @Column(name = "actual_cost", precision = 12, scale = 2)
    private BigDecimal actualCost;

    /** Key of the receipt file in uploads/private. */
    @Column(name = "receipt_url", length = 255)
    private String receiptUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private BookingStatus status = BookingStatus.REQUESTED;
}
