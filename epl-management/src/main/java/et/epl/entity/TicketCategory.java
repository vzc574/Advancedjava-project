package et.epl.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * A ticket category of one fixture (VIP, Covered, Open ...): price and seats.
 * Table: ticket_categories (Stage 15A)
 *
 * {@code sold} is NEVER changed through this entity: it is raised and lowered only by the conditional UPDATEs of
 * TicketCategoryRepository (reserve / release), so two buyers can never take the same last seat.
 */
@Entity
@Table(name = "ticket_categories")
@Getter
@Setter
@NoArgsConstructor
public class TicketCategory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "fixture_id", nullable = false, updatable = false)
    private Fixture fixture;

    @Column(name = "name", nullable = false, length = 40)
    private String name;

    @Column(name = "price", nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(name = "capacity", nullable = false)
    private Integer capacity;

    @Column(name = "sold", nullable = false, insertable = false, updatable = false)
    private Integer sold = 0;

    public int getAvailable() {
        return capacity - (sold == null ? 0 : sold);
    }

    public boolean isSoldOut() {
        return getAvailable() <= 0;
    }
}
