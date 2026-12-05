package et.epl.service;

import et.epl.dto.ExpensePaidForm;
import et.epl.dto.ExpenseRequestForm;
import et.epl.entity.Expense;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ExpenseStatus;
import et.epl.entity.enums.PaymentMethod;
import et.epl.entity.enums.Role;
import et.epl.repository.ClubRepository;
import et.epl.repository.ExpenseRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Spending requests and their approval - the ANTI-CORRUPTION rules:
 * <ul>
 *   <li>MANAGER and DIRECTOR may request; only a DIRECTOR of the same club may approve, reject or mark paid.</li>
 *   <li>The requester can NEVER approve or reject his own request (checked here, in the UPDATE's WHERE,
 *       and by the CHECK constraint approved_by &lt;&gt; requested_by in MySQL).</li>
 *   <li>Status flow only: PENDING -> APPROVED or REJECTED, APPROVED -> PAID. Every change is a conditional
 *       UPDATE ... WHERE status = expected, so two directors cannot decide at the same time.</li>
 *   <li>Reject needs a reason. Paid needs a reference and date, and a receipt when the method is CASH.</li>
 * </ul>
 */
@Service
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final UserRepository userRepository;
    private final ClubRepository clubRepository;
    private final BudgetService budgetService;
    private final ImageStorageService storage;
    private final AuditService auditService;
    private final RiskPolicy riskPolicy;
    private final Clock clock;
    private final et.epl.repository.TripRepository tripRepository;
    private final et.epl.repository.HotelBookingRepository hotelBookingRepository;
    private final et.epl.repository.TransportBookingRepository transportBookingRepository;

    public ExpenseService(ExpenseRepository expenseRepository, UserRepository userRepository,
                          ClubRepository clubRepository, BudgetService budgetService,
                          ImageStorageService storage, AuditService auditService, RiskPolicy riskPolicy, Clock clock,
                          et.epl.repository.TripRepository tripRepository,
                          et.epl.repository.HotelBookingRepository hotelBookingRepository,
                          et.epl.repository.TransportBookingRepository transportBookingRepository) {
        this.expenseRepository = expenseRepository;
        this.userRepository = userRepository;
        this.clubRepository = clubRepository;
        this.budgetService = budgetService;
        this.storage = storage;
        this.auditService = auditService;
        this.riskPolicy = riskPolicy;
        this.clock = clock;
        this.tripRepository = tripRepository;
        this.hotelBookingRepository = hotelBookingRepository;
        this.transportBookingRepository = transportBookingRepository;
    }

    /** Domain events (et.epl.event), delivered to listeners AFTER the commit. Unit tests keep the no-op default. */
    private org.springframework.context.ApplicationEventPublisher domainEvents = e -> { };

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDomainEvents(org.springframework.context.ApplicationEventPublisher domainEvents) {
        this.domainEvents = domainEvents;
    }

    /** Payments go through a gateway (today only the manual one). Unit tests keep the manual default. */
    private et.epl.payment.PaymentGateways payments = et.epl.payment.PaymentGateways.manualOnly();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPayments(et.epl.payment.PaymentGateways payments) {
        this.payments = payments;
    }

    /** A receipt file ready to send to the browser. */
    public record ReceiptFile(Resource resource, String contentType, String fileName) {
    }

    // ------------------------------------------------------------------ request

    @Transactional
    public Expense request(UserPrincipal user, ExpenseRequestForm form, String ip) {
        if (user.getRole() != Role.MANAGER && user.getRole() != Role.DIRECTOR && user.getRole() != Role.MEDICAL) {
            throw new AccessDeniedException("Only managers, directors and medical staff can request spending");
        }
        if (user.getRole() == Role.MEDICAL && form.getCategory() != et.epl.entity.enums.ExpenseCategory.MEDICAL) {
            // Stage 16B: medical staff request MEDICAL expenses only
            throw new AccessDeniedException("Medical staff request MEDICAL expenses only");
        }
        if (user.getClubId() == null) {
            throw new AccessDeniedException("This account is not linked to a club");
        }
        if (form.getCategory() == et.epl.entity.enums.ExpenseCategory.TRANSFER
                || form.getCategory() == et.epl.entity.enums.ExpenseCategory.AGENT_FEE) {
            throw new BusinessRuleException(Msg.t("error.expense.transferFeesAndAgentFees"));
        }
        String receiptKey = hasFile(form.getReceipt()) ? storage.storeReceipt(form.getReceipt()) : null;
        try {
            Expense e = new Expense();
            e.setClub(clubRepository.getReferenceById(user.getClubId()));
            e.setCategory(form.getCategory());
            e.setDescription(form.getDescription().trim());
            e.setAmount(form.getAmount());
            e.setPaymentMethod(form.getPaymentMethod());
            e.setReceiptUrl(receiptKey);
            e.setRequestedBy(userRepository.getReferenceById(user.getId()));
            e.setStatus(ExpenseStatus.PENDING);
            expenseRepository.saveAndFlush(e);

            auditService.log(user.getId(), AuditAction.CREATE, "expenses", e.getId(), null,
                    AuditJson.of("status", "PENDING", "category", e.getCategory(), "amount", e.getAmount(),
                            "paymentMethod", e.getPaymentMethod(), "description", e.getDescription(),
                            "receipt", receiptKey != null), ip);
            domainEvents.publishEvent(new et.epl.event.ExpenseSubmittedEvent(e.getId(), user.getClubId(), e.getCategory().name(),
                    e.getAmount(), user.getId(), isHighRisk(e)));
            return e;
        } catch (RuntimeException ex) {
            storage.deleteReceipt(receiptKey);   // do not keep a file nobody points to
            throw ex;
        }
    }

    /**
     * An expense that is APPROVED at once because the trip it belongs to was approved (TripService).
     * requested_by = the trip's requester, approved_by = the director; they must differ (also a CHECK in MySQL).
     * From here it follows the normal "mark as paid" flow.
     */
    @Transactional
    public Expense createApprovedTripExpense(Integer clubId, Integer tripId, et.epl.entity.enums.ExpenseCategory category,
                                             String description, BigDecimal amount, Integer requesterId,
                                             Integer approverId, String ip) {
        return createPreApproved(clubId, tripId, category, description, amount, requesterId, approverId, "tripId", tripId, ip);
    }

    /**
     * Transfer fee / agent fee of a transfer the LEAGUE approved (TransferApprovalService): APPROVED at once,
     * requested_by = the buying club's user who made the offer / winning bid, approved_by = the admin.
     * The buying club then pays it with the normal "mark as paid" flow.
     */
    @Transactional
    public Expense createApprovedTransferExpense(Integer clubId, Integer transferId, et.epl.entity.enums.ExpenseCategory category,
                                                 String description, BigDecimal amount, Integer requesterId,
                                                 Integer approverId, String ip) {
        if (category != et.epl.entity.enums.ExpenseCategory.TRANSFER && category != et.epl.entity.enums.ExpenseCategory.AGENT_FEE) {
            throw new IllegalArgumentException("Only TRANSFER and AGENT_FEE expenses come from a transfer");
        }
        return createPreApproved(clubId, null, category, description, amount, requesterId, approverId, "transferId", transferId, ip);
    }

    private Expense createPreApproved(Integer clubId, Integer tripId, et.epl.entity.enums.ExpenseCategory category,
                                      String description, BigDecimal amount, Integer requesterId, Integer approverId,
                                      String sourceKey, Integer sourceId, String ip) {
        if (requesterId.equals(approverId)) {
            throw new BusinessRuleException(Msg.t("error.expense.thePersonWhoRequestedThe"));
        }
        if (amount == null || amount.signum() <= 0) {
            throw new BusinessRuleException(Msg.t("error.expense.anExpenseMustBeMore"));
        }
        Expense e = new Expense();
        e.setClub(clubRepository.getReferenceById(clubId));
        e.setTrip(tripId == null ? null : tripRepository.getReferenceById(tripId));
        e.setCategory(category);
        e.setDescription(description.length() > 255 ? description.substring(0, 255) : description);
        e.setAmount(amount);
        e.setPaymentMethod(PaymentMethod.BANK);
        e.setRequestedBy(userRepository.getReferenceById(requesterId));
        e.setApprovedBy(userRepository.getReferenceById(approverId));
        e.setStatus(ExpenseStatus.APPROVED);
        e.setDecisionDate(LocalDateTime.now(clock));
        expenseRepository.save(e);
        auditService.log(approverId, AuditAction.CREATE, "expenses", e.getId(), null,
                AuditJson.of("status", "APPROVED", sourceKey, sourceId, "category", category, "amount", amount,
                        "clubId", clubId), ip);
        return e;
    }

    // ------------------------------------------------------------------ lists

    /** director/expenses: the four tabs. */
    @Transactional(readOnly = true)
    public Map<ExpenseStatus, List<Expense>> tabsForClub(Integer clubId) {
        Map<ExpenseStatus, List<Expense>> tabs = new EnumMap<>(ExpenseStatus.class);
        for (ExpenseStatus status : ExpenseStatus.values()) {
            tabs.put(status, expenseRepository.findTab(clubId, status));
        }
        return tabs;
    }

    /** manager/expense-requests: the user's own requests. */
    @Transactional(readOnly = true)
    public List<Expense> myRequests(Integer userId) {
        return expenseRepository.findMyRequests(userId);
    }

    public boolean isHighRisk(Expense e) {
        return riskPolicy.isHighRisk(e.getAmount(), e.getPaymentMethod());
    }

    /** True if another active director of the club exists (who could approve this user's own request). */
    @Transactional(readOnly = true)
    public boolean otherDirectorExists(Integer clubId, Integer userId) {
        return userRepository.countByClubIdAndRoleAndActiveTrueAndIdNot(clubId, Role.DIRECTOR, userId) > 0;
    }

    // ------------------------------------------------------------------ decisions

    /**
     * PENDING -> APPROVED.
     * @return a yellow budget warning text, or null (the approval is never blocked by the budget)
     */
    @Transactional
    public String approve(Integer expenseId, UserPrincipal director, String ip) {
        Expense e = loadForDecision(expenseId, director);
        requireStatus(e, ExpenseStatus.PENDING, "approved");
        String warning = budgetWarning(e);

        int changed = expenseRepository.decide(expenseId, ExpenseStatus.PENDING, ExpenseStatus.APPROVED,
                userRepository.getReferenceById(director.getId()), LocalDateTime.now(clock), null);
        if (changed == 0) {
            throw concurrentChange();
        }
        auditService.log(director.getId(), AuditAction.APPROVE, "expenses", expenseId,
                AuditJson.of("status", "PENDING"), AuditJson.of("status", "APPROVED", "amount", e.getAmount()), ip);
        domainEvents.publishEvent(new et.epl.event.ExpenseDecidedEvent(expenseId, e.getClub().getId(), "APPROVED", e.getAmount(),
                e.getRequestedBy().getId(), director.getId(), null));
        return warning;
    }

    /** PENDING -> REJECTED, with a required reason. */
    @Transactional
    public void reject(Integer expenseId, UserPrincipal director, String reason, String ip) {
        String cleanReason = reason == null ? "" : reason.trim();
        if (cleanReason.isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.expense.aReasonIsRequiredTo"));
        }
        Expense e = loadForDecision(expenseId, director);
        requireStatus(e, ExpenseStatus.PENDING, "rejected");

        int changed = expenseRepository.decide(expenseId, ExpenseStatus.PENDING, ExpenseStatus.REJECTED,
                userRepository.getReferenceById(director.getId()), LocalDateTime.now(clock), cleanReason);
        if (changed == 0) {
            throw concurrentChange();
        }
        auditService.log(director.getId(), AuditAction.REJECT, "expenses", expenseId,
                AuditJson.of("status", "PENDING"), AuditJson.of("status", "REJECTED", "reason", cleanReason), ip);
        domainEvents.publishEvent(new et.epl.event.ExpenseDecidedEvent(expenseId, e.getClub().getId(), "REJECTED", e.getAmount(),
                e.getRequestedBy().getId(), director.getId(), cleanReason));
    }

    /** APPROVED -> PAID, with reference, date and (for CASH) a receipt. */
    @Transactional
    public void markPaid(Integer expenseId, UserPrincipal director, ExpensePaidForm form, String ip) {
        Expense e = loadForClubDirector(expenseId, director);
        requireStatus(e, ExpenseStatus.APPROVED, "marked as paid");
        if (form.getPaidDate().isAfter(LocalDate.now(clock))) {
            throw new BusinessRuleException(Msg.t("error.expense.thePaidDateCannotBe"));
        }
        boolean newReceipt = hasFile(form.getReceipt());
        if (e.getPaymentMethod() == PaymentMethod.CASH && !newReceipt && e.getReceiptUrl() == null) {
            throw new BusinessRuleException(Msg.t("error.expense.aReceiptIsRequiredFor"));
        }
        et.epl.payment.PaymentResult paid = payments.process(new et.epl.payment.PaymentRequest(
                et.epl.payment.PaymentRequest.PaymentPurpose.EXPENSE, expenseId, e.getClub().getId(), e.getAmount(),
                e.getPaymentMethod(), form.getPaymentReference().trim(), form.getPaidDate(), e.getDescription()));
        String paidReference = paid.reference() == null ? form.getPaymentReference().trim() : paid.reference();
        String receiptKey = newReceipt ? storage.storeReceipt(form.getReceipt()) : null;

        int changed = expenseRepository.markPaid(expenseId, ExpenseStatus.APPROVED, ExpenseStatus.PAID,
                paidReference, form.getPaidDate(), receiptKey);
        if (changed == 0) {
            storage.deleteReceipt(receiptKey);
            throw concurrentChange();
        }
        if (receiptKey != null) {
            storage.deleteReceipt(e.getReceiptUrl());   // the new receipt replaced the old one
        }
        // an expense of an approved trip: the matching booking is now PAID too
        if (e.getTrip() != null) {
            if (e.getCategory() == et.epl.entity.enums.ExpenseCategory.HOTEL) {
                hotelBookingRepository.markSelectedPaid(e.getTrip().getId(), et.epl.entity.enums.BookingStatus.BOOKED,
                        et.epl.entity.enums.BookingStatus.PAID);
            } else if (e.getCategory() == et.epl.entity.enums.ExpenseCategory.TRANSPORT) {
                transportBookingRepository.markSelectedPaid(e.getTrip().getId(), et.epl.entity.enums.BookingStatus.BOOKED,
                        et.epl.entity.enums.BookingStatus.PAID);
            }
        }
        auditService.log(director.getId(), AuditAction.UPDATE, "expenses", expenseId,
                AuditJson.of("status", "APPROVED"),
                AuditJson.of("status", "PAID", "paymentReference", paidReference, "gateway", paid.gateway(),
                        "paidDate", form.getPaidDate(), "receipt", receiptKey != null || e.getReceiptUrl() != null), ip);
        domainEvents.publishEvent(new et.epl.event.ExpenseDecidedEvent(expenseId, e.getClub().getId(), "PAID", e.getAmount(),
                e.getRequestedBy().getId(), director.getId(), null));
    }

    // ------------------------------------------------------------------ receipts

    /**
     * Who may open a receipt: a director of the expense's club, the person who requested it,
     * and the league admin / government auditors. Everyone else gets 403.
     */
    @Transactional(readOnly = true)
    public ReceiptFile receipt(Integer expenseId, UserPrincipal user) {
        Expense e = expenseRepository.findById(expenseId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.expense.expenseNotFound")));
        boolean sameClubDirector = user.getRole() == Role.DIRECTOR && e.getClub().getId().equals(user.getClubId());
        boolean requester = e.getRequestedBy().getId().equals(user.getId());
        boolean oversight = user.getRole() == Role.ADMIN || user.getRole() == Role.GOVERNMENT;
        if (!sameClubDirector && !requester && !oversight) {
            throw new AccessDeniedException("Not allowed to see this receipt");
        }
        if (e.getReceiptUrl() == null) {
            throw new BusinessRuleException(Msg.t("error.expense.thisExpenseHasNoReceipt"));
        }
        String key = e.getReceiptUrl();
        String extension = key.substring(key.lastIndexOf('.'));
        return new ReceiptFile(storage.loadReceipt(key), storage.receiptContentType(key),
                "receipt-expense-" + e.getId() + extension);
    }

    // ------------------------------------------------------------------ helpers

    /** Loads an expense for approve/reject: director of the same club, and NOT the requester. */
    private Expense loadForDecision(Integer expenseId, UserPrincipal director) {
        Expense e = loadForClubDirector(expenseId, director);
        if (e.getRequestedBy().getId().equals(director.getId())) {
            throw new BusinessRuleException(Msg.t("error.expense.youRequestedThisExpenseYourself"));
        }
        return e;
    }

    private Expense loadForClubDirector(Integer expenseId, UserPrincipal director) {
        if (director.getRole() != Role.DIRECTOR) {
            throw new AccessDeniedException("Only a director can do this");
        }
        Expense e = expenseRepository.findById(expenseId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.expense.expenseNotFound")));
        if (!e.getClub().getId().equals(director.getClubId())) {
            throw new AccessDeniedException("Expense of another club");
        }
        return e;
    }

    private static void requireStatus(Expense e, ExpenseStatus expected, String verb) {
        if (e.getStatus() != expected) {
            throw new BusinessRuleException(Msg.t("error.expense.onlyRequestsCanBeThis", expected, verb, e.getStatus()));
        }
    }

    private static BusinessRuleException concurrentChange() {
        return new BusinessRuleException(Msg.t("error.expense.thisRequestWasChangedBy"));
    }

    /** Yellow warning if approving puts the category above the season's budget (BudgetService). */
    private String budgetWarning(Expense e) {
        LocalDate requested = e.getRequestDate() != null ? e.getRequestDate().toLocalDate() : LocalDate.now(clock);
        return budgetService.overBudgetWarning(e.getClub().getId(), e.getCategory(), e.getAmount(), requested);
    }

    private static boolean hasFile(MultipartFile file) {
        return file != null && !file.isEmpty();
    }
}
