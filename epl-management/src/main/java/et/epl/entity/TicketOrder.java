package et.epl.entity;

import et.epl.entity.enums.TicketOrderStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One ticket purchase of a fan (one category, 1..6 seats). Table: ticket_orders (Stage 15A)
 *
 * Buyer name, phone and e-mail are PERSONAL DATA: shown only to the home club's director (refunds), never on public
 * pages or in government reports. Only status and payment columns may change (column rights of epl_app); the
 * changes are conditional UPDATEs in TicketOrderRepository, so this entity is never updated by Hibernate.
 */
@Entity
@Table(name = "ticket_orders")
@Getter
@Setter
@NoArgsConstructor
public class TicketOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    /** Random, not guessable; with the phone number it opens the order page. */
    @Column(name = "order_code", nullable = false, length = 32, updatable = false)
    private String orderCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "fixture_id", nullable = false, updatable = false)
    private Fixture fixture;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false, updatable = false)
    private TicketCategory category;

    @Column(name = "buyer_name", nullable = false, length = 120, updatable = false)
    private String buyerName;

    /** Normalised to +2519XXXXXXXX. */
    @Column(name = "buyer_phone", nullable = false, length = 13, updatable = false)
    private String buyerPhone;

    @Column(name = "buyer_email", length = 120, updatable = false)
    private String buyerEmail;

    @Column(name = "quantity", nullable = false, updatable = false)
    private Integer quantity;

    @Column(name = "total", nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal total;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, updatable = false)
    private TicketOrderStatus status = TicketOrderStatus.PENDING_PAYMENT;

    /** TELEBIRR (online checkout) or MANUAL (paid outside, confirmed by the club); after a manual confirmation the method chosen. */
    @Column(name = "payment_method", nullable = false, length = 20, updatable = false)
    private String paymentMethod;

    @Column(name = "payment_reference", length = 80, updatable = false)
    private String paymentReference;

    /** The club user who confirmed a manual payment (null for online payments). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "confirmed_by", updatable = false)
    private User confirmedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private LocalDateTime expiresAt;

    @Column(name = "paid_at", updatable = false)
    private LocalDateTime paidAt;
}
