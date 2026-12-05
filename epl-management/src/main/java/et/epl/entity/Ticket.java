package et.epl.entity;

import et.epl.entity.enums.TicketStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * One seat of a PAID order. Table: tickets (Stage 15A)
 *
 * ticket_code = 128 random bits (32 hex characters); the QR code holds it plus an HMAC signature
 * (TicketCodes). VALID -> USED only by the conditional UPDATE of TicketRepository.markUsed, so a ticket enters once.
 */
@Entity
@Table(name = "tickets")
@Getter
@Setter
@NoArgsConstructor
public class Ticket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private TicketOrder order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false, updatable = false)
    private TicketCategory category;

    @Column(name = "ticket_code", nullable = false, length = 32, updatable = false)
    private String ticketCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, updatable = false)
    private TicketStatus status = TicketStatus.VALID;

    @Column(name = "scanned_at", updatable = false)
    private LocalDateTime scannedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "scanned_by", updatable = false)
    private User scannedBy;

    @Column(name = "gate", length = 30, updatable = false)
    private String gate;
}
