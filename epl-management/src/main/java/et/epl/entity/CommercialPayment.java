package et.epl.entity;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One expected payment of a sponsorship contract. receivedDate is null until it is paid.
 * Table: commercial_payments
 */
@Entity
@Table(name = "commercial_payments")
@Getter
@Setter
@NoArgsConstructor
public class CommercialPayment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "contract_id", nullable = false)
    private SponsorshipContract contract;

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "received_date")
    private LocalDate receivedDate;

    @Column(name = "reference", length = 80)
    private String reference;

    // ---- added by migration_v5.sql ----
    /** The income row created when this payment was received (null for league TV money and unpaid rows). */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "income_id")
    private Income income;

    /** Future payment of a contract that was ended early: no longer expected. */
    @Column(name = "is_cancelled", nullable = false)
    private Boolean isCancelled = Boolean.FALSE;

    /** League TV payments: when the money was shared out between the clubs. */
    @Column(name = "distributed_at")
    private java.time.LocalDateTime distributedAt;

    public boolean isReceived() {
        return receivedDate != null;
    }

    public boolean isOverdue(LocalDate today) {
        return receivedDate == null && !Boolean.TRUE.equals(isCancelled) && dueDate.isBefore(today);
    }
}
