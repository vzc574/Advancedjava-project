package et.epl.service.ticket;

import et.epl.dto.TicketBuyForm;
import et.epl.entity.Fixture;
import et.epl.entity.Ticket;
import et.epl.entity.TicketCategory;
import et.epl.entity.TicketOrder;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.FixtureStatus;
import et.epl.entity.enums.PaymentMethod;
import et.epl.entity.enums.TicketOrderStatus;
import et.epl.event.FixturePostponedEvent;
import et.epl.payment.ManualPaymentGateway;
import et.epl.payment.OnlineCheckout;
import et.epl.payment.PaymentGateways;
import et.epl.payment.PaymentRequest;
import et.epl.payment.PaymentResult;
import et.epl.repository.FixtureRepository;
import et.epl.repository.TicketCategoryRepository;
import et.epl.repository.TicketOrderRepository;
import et.epl.repository.TicketRepository;
import et.epl.repository.UserRepository;
import et.epl.service.AuditJson;
import et.epl.service.AuditService;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.SettingsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Stage 15A, the fan side of the ticketing: what is on sale, ordering (seats reserved at once), paying, the order page,
 * the expiry of unpaid orders and the cancellation of a postponed fixture's orders.
 *
 * <p>NEVER OVERSOLD: {@link TicketCategoryRepository#reserve} is one conditional UPDATE
 * ({@code sold = sold + q WHERE sold + q <= capacity}) inside the order transaction; MySQL's row lock makes concurrent
 * buyers wait for each other, and the CHECK sold &lt;= capacity is the last line of defence.
 *
 * <p>PRIVACY: buyer name, phone and e-mail are stored for refunds and shown only to the home club's director
 * (TicketSalesService.refundList); they are never written to the audit log or shown on public pages.
 */
@Service
public class TicketOrderService {

    private static final Logger log = LoggerFactory.getLogger(TicketOrderService.class);
    /** payment_method of an order that will be paid outside the system and confirmed by the club. */
    public static final String MANUAL = "MANUAL";

    private final FixtureRepository fixtureRepository;
    private final TicketCategoryRepository categoryRepository;
    private final TicketOrderRepository orderRepository;
    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final TicketCodes codes;
    private final SettingsService settings;
    private final PaymentGateways payments;
    private final AuditService auditService;
    private final Clock clock;
    private final int paymentMinutes;

    public TicketOrderService(FixtureRepository fixtureRepository, TicketCategoryRepository categoryRepository,
                              TicketOrderRepository orderRepository, TicketRepository ticketRepository,
                              UserRepository userRepository, TicketCodes codes, SettingsService settings,
                              PaymentGateways payments, AuditService auditService, Clock clock,
                              @Value("${app.tickets.payment-minutes:15}") int paymentMinutes) {
        this.fixtureRepository = fixtureRepository;
        this.categoryRepository = categoryRepository;
        this.orderRepository = orderRepository;
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
        this.codes = codes;
        this.settings = settings;
        this.payments = payments;
        this.auditService = auditService;
        this.clock = clock;
        this.paymentMinutes = paymentMinutes;
    }

    // ===================================================================== what is on sale

    /** A fixture on sale with its categories; no buyer data. */
    public record SaleFixture(Fixture fixture, List<TicketCategory> categories) {
        public BigDecimal minPrice() {
            return categories.stream().map(TicketCategory::getPrice).min(Comparator.naturalOrder()).orElse(BigDecimal.ZERO);
        }

        public BigDecimal maxPrice() {
            return categories.stream().map(TicketCategory::getPrice).max(Comparator.naturalOrder()).orElse(BigDecimal.ZERO);
        }

        public boolean isSoldOut() {
            return categories.stream().allMatch(TicketCategory::isSoldOut);
        }
    }

    @Transactional(readOnly = true)
    public List<SaleFixture> onSale() {
        List<Fixture> fixtures = fixtureRepository.findOnSale(LocalDateTime.now(clock));
        if (fixtures.isEmpty()) {
            return List.of();
        }
        Map<Integer, List<TicketCategory>> cats = categoryRepository.findByFixtureIdInOrderByPriceDesc(
                fixtures.stream().map(Fixture::getId).toList()).stream()
                .collect(Collectors.groupingBy(c -> c.getFixture().getId()));
        List<SaleFixture> list = new ArrayList<>();
        for (Fixture f : fixtures) {
            List<TicketCategory> c = cats.getOrDefault(f.getId(), List.of());
            if (!c.isEmpty()) {
                list.add(new SaleFixture(f, c));
            }
        }
        return list;
    }

    /** One fixture on sale, else 404. */
    @Transactional(readOnly = true)
    public SaleFixture onSale(Integer fixtureId) {
        Fixture f = fixtureRepository.findFull(fixtureId).filter(this::isOnSale)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        List<TicketCategory> cats = categoryRepository.findByFixtureIdOrderByPriceDesc(fixtureId);
        if (cats.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return new SaleFixture(f, cats);
    }

    private boolean isOnSale(Fixture f) {
        return Boolean.TRUE.equals(f.getTicketSalesOpen()) && f.getStatus() == FixtureStatus.SCHEDULED
                && f.getMatchDate().isAfter(LocalDateTime.now(clock));
    }

    public int paymentMinutes() {
        return paymentMinutes;
    }

    public int maxPerOrder() {
        return settings.ticketMaxPerOrder();
    }

    public int maxPerPhone() {
        return settings.ticketMaxPerPhone();
    }

    /** True if fans pay online (dev: the mock Telebirr); false = they pay outside and the club confirms. */
    public boolean hasOnlineCheckout() {
        return payments.onlineCheckout().isPresent();
    }

    // ===================================================================== ordering

    /**
     * Reserves the seats and creates the order (PENDING_PAYMENT, expires after app.tickets.payment-minutes).
     * Checks: sale open, category of this fixture, max per order, max per phone and fixture, free seats.
     */
    @Transactional
    public TicketOrder placeOrder(Integer fixtureId, TicketBuyForm form, String ip) {
        String phone = PhoneNumbers.normalise(form.getBuyerPhone())
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.ticket.phone")));
        // the fixture row lock puts orders of one fixture in a queue, so the per-phone limit cannot be beaten
        // by sending two orders at the same moment
        Fixture fixture = fixtureRepository.findByIdForUpdate(fixtureId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!isOnSale(fixture)) {
            throw new BusinessRuleException(Msg.t("error.ticket.notOnSale"));
        }
        TicketCategory category = categoryRepository.findById(form.getCategoryId())
                .filter(c -> c.getFixture().getId().equals(fixtureId))
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.ticket.category")));
        int quantity = form.getQuantity();
        int maxOrder = settings.ticketMaxPerOrder();
        if (quantity < 1 || quantity > maxOrder) {
            throw new BusinessRuleException(Msg.t("error.ticket.maxPerOrder", maxOrder));
        }
        long held = orderRepository.seatsOfPhone(fixtureId, phone);
        int maxPhone = settings.ticketMaxPerPhone();
        if (held + quantity > maxPhone) {
            throw new BusinessRuleException(Msg.t("error.ticket.maxPerPhone", maxPhone, Math.max(0, maxPhone - held)));
        }
        if (categoryRepository.reserve(category.getId(), quantity) == 0) {
            Integer sold = categoryRepository.soldNow(category.getId());
            int left = category.getCapacity() - (sold == null ? 0 : sold);
            throw new BusinessRuleException(left <= 0 ? Msg.t("error.ticket.soldOut", category.getName())
                    : Msg.t("error.ticket.onlyLeft", left, category.getName()));
        }

        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        TicketOrder o = new TicketOrder();
        o.setOrderCode(codes.newOrderCode());
        o.setFixture(fixture);
        o.setCategory(category);
        o.setBuyerName(form.getBuyerName().trim());
        o.setBuyerPhone(phone);
        o.setBuyerEmail(form.getBuyerEmail() == null || form.getBuyerEmail().isBlank() ? null : form.getBuyerEmail().trim());
        o.setQuantity(quantity);
        o.setTotal(category.getPrice().multiply(BigDecimal.valueOf(quantity)));
        o.setStatus(TicketOrderStatus.PENDING_PAYMENT);
        o.setPaymentMethod(hasOnlineCheckout() ? PaymentMethod.TELEBIRR.name() : MANUAL);
        o.setCreatedAt(now);
        o.setExpiresAt(now.plusMinutes(paymentMinutes));
        orderRepository.saveAndFlush(o);

        // no name / phone in the audit log (personal data)
        auditService.log(null, AuditAction.CREATE, "ticket_orders", o.getId(), null,
                AuditJson.of("status", "PENDING_PAYMENT", "fixtureId", fixtureId, "categoryId", category.getId(),
                        "quantity", quantity, "total", o.getTotal()), ip);
        return o;
    }

    // ===================================================================== the order page

    public record OrderView(TicketOrder order, List<Ticket> tickets) {
        public boolean isPaid() {
            return order.getStatus() == TicketOrderStatus.PAID;
        }

        public boolean isPending() {
            return order.getStatus() == TicketOrderStatus.PENDING_PAYMENT;
        }

        public String maskedPhone() {
            return PhoneNumbers.masked(order.getBuyerPhone());
        }
    }

    /** The order of a code, else 404. */
    @Transactional(readOnly = true)
    public OrderView order(String orderCode) {
        TicketOrder o = findByCode(orderCode).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        List<Ticket> tickets = o.getStatus() == TicketOrderStatus.PAID ? ticketRepository.findByOrder(o.getId()) : List.of();
        return new OrderView(o, tickets);
    }

    /** "Find my tickets": the order only if the phone number is the one of the order. */
    @Transactional(readOnly = true)
    public Optional<TicketOrder> find(String orderCode, String phone) {
        Optional<String> p = PhoneNumbers.normalise(phone);
        Optional<TicketOrder> o = findByCode(orderCode);
        if (p.isEmpty() || o.isEmpty()) {
            return Optional.empty();
        }
        boolean same = MessageDigest.isEqual(p.get().getBytes(StandardCharsets.UTF_8),
                o.get().getBuyerPhone().getBytes(StandardCharsets.UTF_8));
        return same ? o : Optional.empty();
    }

    private Optional<TicketOrder> findByCode(String code) {
        if (code == null) {
            return Optional.empty();
        }
        String c = code.trim().toUpperCase().replaceAll("[\\s-]", "");
        return c.matches("[0-9A-Z]{16}") ? orderRepository.findByCode(c) : Optional.empty();
    }

    // ===================================================================== payment

    /**
     * Starts the online payment of a waiting order: returns the provider's URL, or empty when there is no online
     * checkout (production today: the fan pays outside and the club confirms).
     */
    @Transactional(readOnly = true)
    public Optional<String> startPayment(String orderCode) {
        TicketOrder o = findByCode(orderCode).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireWaiting(o);
        Optional<OnlineCheckout> checkout = payments.onlineCheckout();
        return checkout.map(c -> c.startCheckout(request(o, null), o.getOrderCode()));
    }

    /** The provider says the transaction succeeded: verify it with the gateway and mark the order PAID. */
    @Transactional
    public TicketOrder confirmOnline(String orderCode, String transactionId, String ip) {
        TicketOrder o = findByCode(orderCode).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        OnlineCheckout checkout = payments.onlineCheckout()
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.ticket.noOnlinePayment")));
        PaymentResult r = payments.process(request(o, transactionId), checkout.name());
        markPaid(o, r.reference(), PaymentMethod.TELEBIRR.name(), null, r.gateway(), ip);
        return o;
    }

    /**
     * A club user (director) confirms a payment received outside the system (Telebirr app, bank, cash) with its reference.
     * Only for orders of the club's own home fixtures.
     */
    @Transactional
    public TicketOrder confirmManual(Integer orderId, Integer clubId, Integer userId, PaymentMethod method, String reference,
                                     String ip) {
        TicketOrder o = orderRepository.findById(orderId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.ticket.orderNotFound")));
        if (!o.getFixture().getHomeClub().getId().equals(clubId)) {
            throw new AccessDeniedException("Not an order of your club");
        }
        if (reference == null || reference.isBlank()) {
            throw new BusinessRuleException(Msg.t("error.ticket.referenceRequired"));
        }
        PaymentRequest req = new PaymentRequest(PaymentRequest.PaymentPurpose.TICKETS, o.getId(), clubId, o.getTotal(), method,
                reference.trim(), LocalDate.now(clock), "ticket order");
        PaymentResult r = payments.process(req, ManualPaymentGateway.NAME);
        markPaid(o, r.reference(), method.name(), userId, r.gateway(), ip);
        return o;
    }

    private PaymentRequest request(TicketOrder o, String reference) {
        return new PaymentRequest(PaymentRequest.PaymentPurpose.TICKETS, o.getId(), o.getFixture().getHomeClub().getId(),
                o.getTotal(), PaymentMethod.TELEBIRR, reference, LocalDate.now(clock), "ticket order");
    }

    private void requireWaiting(TicketOrder o) {
        if (o.getStatus() != TicketOrderStatus.PENDING_PAYMENT || !o.getExpiresAt().isAfter(LocalDateTime.now(clock))) {
            throw new BusinessRuleException(Msg.t("error.ticket.notWaiting"));
        }
    }

    /** PENDING_PAYMENT -> PAID (conditional: not expired, not paid twice) and one ticket per seat. */
    private void markPaid(TicketOrder o, String reference, String method, Integer userId, String gateway, String ip) {
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        String ref = reference == null ? null : (reference.length() > 80 ? reference.substring(0, 80) : reference);
        if (orderRepository.markPaid(o.getId(), now, ref, method, userId) == 0) {
            throw new BusinessRuleException(Msg.t("error.ticket.notWaiting"));
        }
        List<Ticket> tickets = new ArrayList<>();
        for (int i = 0; i < o.getQuantity(); i++) {
            Ticket t = new Ticket();
            t.setOrder(o);
            t.setCategory(o.getCategory());
            t.setTicketCode(codes.newTicketCode());
            tickets.add(t);
        }
        ticketRepository.saveAll(tickets);
        o.setStatus(TicketOrderStatus.PAID);
        o.setPaidAt(now);
        o.setPaymentReference(ref);
        o.setPaymentMethod(method);
        auditService.log(userId, AuditAction.UPDATE, "ticket_orders", o.getId(), AuditJson.of("status", "PENDING_PAYMENT"),
                AuditJson.of("status", "PAID", "method", method, "reference", ref, "gateway", gateway,
                        "tickets", tickets.size(), "total", o.getTotal()), ip);
    }

    // ===================================================================== expiry

    /**
     * Expires every unpaid order whose time is over and gives its seats back. Safe to run twice or at the same time
     * on two servers: only the run whose conditional UPDATE changed the order releases its seats.
     */
    @Transactional
    public int expireDue() {
        LocalDateTime now = LocalDateTime.now(clock);
        int expired = 0;
        for (Integer id : orderRepository.findExpiredIds(now)) {
            if (orderRepository.markExpired(id, now) == 1) {
                TicketOrder o = orderRepository.findById(id).orElseThrow();
                categoryRepository.release(o.getCategory().getId(), o.getQuantity());
                expired++;
            }
        }
        if (expired > 0) {
            auditService.log(null, AuditAction.UPDATE, "ticket_orders", null, AuditJson.of("status", "PENDING_PAYMENT"),
                    AuditJson.of("status", "EXPIRED", "orders", expired), null);
            log.info("{} unpaid ticket order(s) expired, seats released", expired);
        }
        return expired;
    }

    // ===================================================================== postponed fixture

    /** The fixture was postponed: waiting orders CANCELLED, paid orders REFUNDED (tickets CANCELLED), seats released. */
    @EventListener
    @Transactional
    public void onFixturePostponed(FixturePostponedEvent e) {
        cancelForFixture(e.fixtureId(), e.adminId(), e.ip());
    }

    @Transactional
    public int[] cancelForFixture(Integer fixtureId, Integer userId, String ip) {
        int cancelled = 0;
        int refunded = 0;
        for (TicketOrder o : orderRepository.findByFixtureAndStatus(fixtureId,
                EnumSet.of(TicketOrderStatus.PENDING_PAYMENT, TicketOrderStatus.PAID))) {
            boolean paid = o.getStatus() == TicketOrderStatus.PAID;
            String to = paid ? TicketOrderStatus.REFUNDED.name() : TicketOrderStatus.CANCELLED.name();
            if (orderRepository.changeStatus(o.getId(), o.getStatus().name(), to) == 1) {
                if (paid) {
                    ticketRepository.cancelOrder(o.getId());
                    refunded++;
                } else {
                    cancelled++;
                }
                categoryRepository.release(o.getCategory().getId(), o.getQuantity());
            }
        }
        fixtureRepository.findById(fixtureId).ifPresent(f -> f.setTicketSalesOpen(Boolean.FALSE));
        if (cancelled + refunded > 0) {
            auditService.log(userId, AuditAction.UPDATE, "ticket_orders", null, null,
                    AuditJson.of("fixtureId", fixtureId, "cancelled", cancelled, "refunded", refunded,
                            "reason", "fixture postponed"), ip);
        }
        return new int[]{cancelled, refunded};
    }
}
