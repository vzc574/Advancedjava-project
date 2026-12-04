package et.epl.entity;

import et.epl.entity.enums.ContractStatus;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A player's contract with a club.
 * Table: contracts
 */
@Entity
@Table(name = "contracts")
@Getter
@Setter
@NoArgsConstructor
public class Contract {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false)
    private Player player;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "club_id", nullable = false)
    private Club club;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "monthly_wage", nullable = false, precision = 12, scale = 2)
    private BigDecimal monthlyWage;

    @Column(name = "signing_bonus", precision = 12, scale = 2)
    private BigDecimal signingBonus = BigDecimal.ZERO;

    @Column(name = "bonus_terms", length = 255)
    private String bonusTerms;

    @Column(name = "release_clause", precision = 14, scale = 2)
    private BigDecimal releaseClause;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private ContractStatus status = ContractStatus.ACTIVE;

    @Generated   // filled in by MySQL (DEFAULT CURRENT_TIMESTAMP) and read back after insert
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;
}
