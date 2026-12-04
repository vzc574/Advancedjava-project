package et.epl.entity;

import et.epl.entity.enums.PerDiemStatus;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Daily allowance for one person on one trip.
 * Table: per_diems
 */
@Entity
@Table(name = "per_diems")
@Getter
@Setter
@NoArgsConstructor
public class PerDiem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trip_id", nullable = false)
    private Trip trip;

    /** A staff member travelling (null for a player; exactly one of user / player is set). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    /** A player travelling (migration_v6.sql). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "player_id")
    private Player player;

    public java.math.BigDecimal getTotal() {
        return dailyAmount.multiply(java.math.BigDecimal.valueOf(days));
    }

    public String getPersonName() {
        return player != null ? player.getFirstName() + " " + player.getLastName() : user.getFullName();
    }

    @Column(name = "daily_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal dailyAmount;

    @Column(name = "days", nullable = false)
    private Integer days;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private PerDiemStatus status = PerDiemStatus.UNPAID;

    @Column(name = "paid_date")
    private LocalDate paidDate;
}
