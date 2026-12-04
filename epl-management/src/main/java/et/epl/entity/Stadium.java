package et.epl.entity;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * A stadium where matches are played.
 * Table: stadiums
 */
@Entity
@Table(name = "stadiums")
@Getter
@Setter
@NoArgsConstructor
public class Stadium {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "city", nullable = false, length = 80)
    private String city;

    @Column(name = "owner_name", length = 120)
    private String ownerName;

    @Column(name = "capacity")
    private Integer capacity;

    @Column(name = "rental_fee", precision = 12, scale = 2)
    private BigDecimal rentalFee = BigDecimal.ZERO;

    @Column(name = "revenue_share_percent", precision = 5, scale = 2)
    private BigDecimal revenueSharePercent = BigDecimal.ZERO;

    // added by migration_v2.sql
    @Column(name = "photo_url", length = 255)
    private String photoUrl;
}
