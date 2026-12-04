package et.epl.entity;

import et.epl.entity.enums.MovementType;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;

import java.time.LocalDateTime;

/**
 * Stock coming into or going out of the club store.
 * Table: stock_movements
 *
 * INSERT ONLY: the epl_app database user cannot UPDATE or DELETE this table.
 * {@code @Immutable} makes Hibernate ignore changes to loaded rows, so it never sends an UPDATE.
 * To correct a mistake, insert a new correcting row.
 */
@Entity
@Table(name = "stock_movements")
@Immutable
@Getter
@Setter
@NoArgsConstructor
public class StockMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private InventoryItem item;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false)
    private MovementType type;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "issued_to")
    private User issuedTo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recorded_by", nullable = false)
    private User recordedBy;

    @Generated   // filled in by MySQL (DEFAULT CURRENT_TIMESTAMP) and read back after insert
    @Column(name = "date", insertable = false, updatable = false)
    private LocalDateTime date;

    @Column(name = "note", length = 255)
    private String note;

    // ---- added by migration_v6.sql ----
    /** Items can also be issued to a player (issuedTo = a staff user). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "issued_to_player_id")
    private Player issuedToPlayer;

    /** Why stock was LOST or changed by a stock check. */
    @Column(name = "reason", length = 255)
    private String reason;

    /** IN: the paid EQUIPMENT expense the items were bought with. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "expense_id")
    private Expense expense;
}
