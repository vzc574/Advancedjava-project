package et.epl.entity;

import et.epl.entity.enums.PlayerDecision;
import et.epl.entity.enums.SellerDecision;
import et.epl.entity.enums.TransferStatus;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A player transfer. fromClub is null for a free agent; listing is set when it came from an auction.
 * Table: transfers
 */
@Entity
@Table(name = "transfers")
@Getter
@Setter
@NoArgsConstructor
public class Transfer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false)
    private Player player;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "from_club_id")
    private Club fromClub;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_club_id", nullable = false)
    private Club toClub;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "listing_id")
    private TransferListing listing;

    @Column(name = "fee", nullable = false, precision = 14, scale = 2)
    private BigDecimal fee = BigDecimal.ZERO;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "agent_id")
    private Agent agent;

    @Column(name = "agent_commission", precision = 12, scale = 2)
    private BigDecimal agentCommission = BigDecimal.ZERO;

    @Column(name = "transfer_date", nullable = false)
    private LocalDate transferDate;

    @Column(name = "proposed_monthly_wage", precision = 12, scale = 2)
    private BigDecimal proposedMonthlyWage;

    @Column(name = "proposed_start_date")
    private LocalDate proposedStartDate;

    @Column(name = "proposed_end_date")
    private LocalDate proposedEndDate;

    @Column(name = "proposed_release_clause", precision = 14, scale = 2)
    private BigDecimal proposedReleaseClause;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private TransferStatus status = TransferStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "player_decision", nullable = false)
    private PlayerDecision playerDecision = PlayerDecision.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "seller_decision", nullable = false)
    private SellerDecision sellerDecision = SellerDecision.NOT_NEEDED;

    @Column(name = "player_decision_note", length = 255)
    private String playerDecisionNote;

    @Column(name = "rejection_reason", length = 255)
    private String rejectionReason;

    @Column(name = "fee_explanation", length = 255)
    private String feeExplanation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requested_by")
    private User requestedBy;

    @Generated   // DEFAULT CURRENT_TIMESTAMP, read back after insert
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    /** What happens next, in plain words (my bids, transfer page, admin). */
    public String step() {
        return switch (status) {
            case AWAITING_SELLER -> "Waiting for the selling club to accept the offer";
            case AWAITING_PLAYER -> hasTerms() ? "Waiting for the player to accept the contract offer"
                    : "The buying club must enter the contract offer";
            case PENDING -> "Waiting for league approval";
            case APPROVED -> "Completed - approved by the league";
            case REJECTED -> "Rejected" + (rejectionReason == null ? "" : ": " + rejectionReason);
            case CANCELLED -> "Cancelled";
        };
    }

    /** true when the terms (wage, dates) have been entered by the buying club. */
    public boolean hasTerms() {
        return proposedMonthlyWage != null && proposedStartDate != null && proposedEndDate != null;
    }

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by")
    private User approvedBy;
}
