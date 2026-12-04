package et.epl.entity;

import et.epl.entity.enums.PaymentSchedule;
import et.epl.entity.enums.SponsorshipType;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A sponsorship, TV or kit deal. club is null for a league-wide deal.
 * Table: sponsorship_contracts
 */
@Entity
@Table(name = "sponsorship_contracts")
@Getter
@Setter
@NoArgsConstructor
public class SponsorshipContract {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "club_id")
    private Club club;

    @Column(name = "sponsor_name", nullable = false, length = 120)
    private String sponsorName;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false)
    private SponsorshipType type;

    @Column(name = "value", nullable = false, precision = 14, scale = 2)
    private BigDecimal value;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    // ---- added by migration_v5.sql: ended early (contracts are never deleted) ----
    @Column(name = "ended_on")
    private LocalDate endedOn;

    @Column(name = "end_reason", length = 255)
    private String endReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_schedule")
    private PaymentSchedule paymentSchedule = PaymentSchedule.YEARLY;

    @Column(name = "document_url", length = 255)
    private String documentUrl;
}
