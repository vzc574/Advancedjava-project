package et.epl.entity;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One club's share of one league TV payment (migration_v5.sql).
 * INSERT ONLY: UNIQUE(payment_id, club_id) in MySQL makes a second distribution of a payment impossible.
 */
@Entity
@Table(name = "tv_distributions")
@Immutable
@Getter
@Setter
@NoArgsConstructor
public class TvDistribution {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false)
    private CommercialPayment payment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @Column(name = "league_position", nullable = false)
    private Integer leaguePosition;

    @Column(name = "equal_share", nullable = false, precision = 14, scale = 2)
    private BigDecimal equalShare;

    @Column(name = "performance_share", nullable = false, precision = 14, scale = 2)
    private BigDecimal performanceShare;

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "income_id", nullable = false)
    private Income income;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "distributed_by", nullable = false)
    private User distributedBy;

    @Generated
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;
}
