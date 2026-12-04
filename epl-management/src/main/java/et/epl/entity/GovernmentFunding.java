package et.epl.entity;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Money the government gives to a club.
 * Table: government_funding
 *
 * INSERT ONLY: the epl_app database user cannot UPDATE or DELETE this table.
 * {@code @Immutable} makes Hibernate ignore changes to loaded rows, so it never sends an UPDATE.
 * To correct a mistake, insert a new correcting row.
 */
@Entity
@Table(name = "government_funding")
@Immutable
@Getter
@Setter
@NoArgsConstructor
public class GovernmentFunding {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "date", nullable = false)
    private LocalDate date;

    @Column(name = "budget_year", nullable = false, length = 9)
    private String budgetYear;

    @Column(name = "purpose", length = 255)
    private String purpose;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recorded_by", nullable = false)
    private User recordedBy;

    /** Set on a correcting row (negative amount): the wrong row it corrects. Funding rows are never changed. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "corrects_funding_id")
    private GovernmentFunding correctsFunding;

    @Column(name = "note", length = 255)
    private String note;
}
