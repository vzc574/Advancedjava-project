package et.epl.entity;

import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.ExpenseStatus;
import et.epl.entity.enums.PaymentMethod;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Money spent by a club. approvedBy must be a different user than requestedBy (CHECK in MySQL).
 * Table: expenses
 */
@Entity
@Table(name = "expenses")
@Getter
@Setter
@NoArgsConstructor
public class Expense {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    /** Set for the expenses created by an approved trip (migration_v6.sql). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "trip_id")
    private Trip trip;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false)
    private ExpenseCategory category;

    @Column(name = "description", nullable = false, length = 255)
    private String description;

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method")
    private PaymentMethod paymentMethod = PaymentMethod.BANK;

    @Column(name = "receipt_no", length = 80)
    private String receiptNo;

    /** Key of the uploaded receipt file in uploads/private, e.g. "receipts/9c1e....pdf" (migration_v3.sql). */
    @Column(name = "receipt_url", length = 255)
    private String receiptUrl;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requested_by", nullable = false)
    private User requestedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by")
    private User approvedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private ExpenseStatus status = ExpenseStatus.PENDING;

    @Generated   // filled in by MySQL (DEFAULT CURRENT_TIMESTAMP) and read back after insert
    @Column(name = "request_date", insertable = false, updatable = false)
    private LocalDateTime requestDate;

    @Column(name = "decision_date")
    private LocalDateTime decisionDate;

    // ---- added by migration_v3.sql ----
    @Column(name = "rejection_reason", length = 255)
    private String rejectionReason;

    @Column(name = "payment_reference", length = 80)
    private String paymentReference;

    @Column(name = "paid_date")
    private LocalDate paidDate;
}
