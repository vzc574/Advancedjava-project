package et.epl.entity;

import et.epl.entity.enums.IncomeSource;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Money received by a club.
 * Table: incomes
 *
 * INSERT ONLY: the epl_app database user cannot UPDATE or DELETE this table.
 * {@code @Immutable} makes Hibernate ignore changes to loaded rows, so it never sends an UPDATE.
 * To correct a mistake, insert a new correcting row.
 */
@Entity
@Table(name = "incomes")
@Immutable
@Getter
@Setter
@NoArgsConstructor
public class Income {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false)
    private IncomeSource source;

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "date", nullable = false)
    private LocalDate date;

    @Column(name = "reference", length = 80)
    private String reference;

    @Column(name = "description", length = 255)
    private String description;

    // ---- added by migration_v3.sql: reversals (a wrong income is corrected by a new reversal row) ----
    @Column(name = "is_reversal", nullable = false)
    private Boolean isReversal = Boolean.FALSE;

    /** The wrong income this row cancels (only for reversal rows). An income can be reversed once (UNIQUE). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reverses_income_id")
    private Income reversesIncome;

    @Column(name = "reversal_reason", length = 255)
    private String reversalReason;

    /** Amount with sign for totals: reversals count as minus. */
    public java.math.BigDecimal getSignedAmount() {
        return Boolean.TRUE.equals(isReversal) ? amount.negate() : amount;
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recorded_by", nullable = false)
    private User recordedBy;

    @Generated   // filled in by MySQL (DEFAULT CURRENT_TIMESTAMP) and read back after insert
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;
}
