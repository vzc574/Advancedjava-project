package et.epl.entity;

import et.epl.entity.enums.PaymentMethod;
import et.epl.entity.enums.WageStatus;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One month of wages for one contract. month is the first day of the month.
 * Table: wage_payments
 */
@Entity
@Table(name = "wage_payments")
@Getter
@Setter
@NoArgsConstructor
public class WagePayment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "contract_id", nullable = false)
    private Contract contract;

    @Column(name = "month", nullable = false)
    private LocalDate month;

    @Column(name = "amount_due", nullable = false, precision = 12, scale = 2)
    private BigDecimal amountDue;

    @Column(name = "amount_paid", precision = 12, scale = 2)
    private BigDecimal amountPaid = BigDecimal.ZERO;

    @Column(name = "payment_date")
    private LocalDate paymentDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method")
    private PaymentMethod paymentMethod;

    @Column(name = "payment_reference", length = 80)
    private String paymentReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private WageStatus status = WageStatus.UNPAID;
}
