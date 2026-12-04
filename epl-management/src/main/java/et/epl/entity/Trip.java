package et.epl.entity;

import et.epl.entity.enums.TripStatus;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/**
 * An away trip. approvedBy must be a different user than requestedBy (CHECK in MySQL).
 * Table: trips
 */
@Entity
@Table(name = "trips")
@Getter
@Setter
@NoArgsConstructor
public class Trip {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fixture_id")
    private Fixture fixture;

    @Column(name = "destination", nullable = false, length = 80)
    private String destination;

    @Column(name = "departure_date", nullable = false)
    private LocalDate departureDate;

    @Column(name = "return_date", nullable = false)
    private LocalDate returnDate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requested_by", nullable = false)
    private User requestedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by")
    private User approvedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private TripStatus status = TripStatus.PENDING;

    // ---- added by migration_v6.sql ----
    /** Why a quote that is not the cheapest was selected (required in that case). */
    @Column(name = "selection_justification", length = 255)
    private String selectionJustification;

    @Column(name = "rejection_reason", length = 255)
    private String rejectionReason;

    /** Selected hotel + selected transport + all per diems. */
    @Column(name = "planned_total", precision = 14, scale = 2)
    private java.math.BigDecimal plannedTotal;

    /** Actual hotel + actual transport + all per diems (when completed). */
    @Column(name = "actual_total", precision = 14, scale = 2)
    private java.math.BigDecimal actualTotal;

    @Column(name = "travelling_count")
    private Integer travellingCount;

    /** Explanation required when the trip was over budget. */
    @Column(name = "completion_note", length = 255)
    private String completionNote;
}
