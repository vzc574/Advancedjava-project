package et.epl.service;

import et.epl.dto.ContractForm;
import et.epl.dto.PaymentReceivedForm;
import et.epl.entity.CommercialPayment;
import et.epl.entity.Income;
import et.epl.entity.SponsorshipContract;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.IncomeSource;
import et.epl.entity.enums.PaymentSchedule;
import et.epl.entity.enums.Role;
import et.epl.entity.enums.SponsorshipType;
import et.epl.repository.ClubRepository;
import et.epl.repository.CommercialPaymentRepository;
import et.epl.repository.IncomeRepository;
import et.epl.repository.SponsorshipContractRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sponsorship, kit supplier and league TV contracts with their payment schedules.
 * <ul>
 *   <li>Creating a contract creates its whole payment schedule in the same transaction; the payments add up
 *       EXACTLY to the contract value (the rounding difference goes on the last payment).</li>
 *   <li>Receiving a payment of a club contract creates ONE income row in the same transaction and links it;
 *       a payment can be received only once (conditional UPDATE + UNIQUE(income_id) in MySQL).</li>
 *   <li>Contracts are never deleted: they can be ended early with a reason; later payments are cancelled.</li>
 * </ul>
 */
@Service
public class CommercialService {

    /** Types a director may create on the Sponsorship and Kit supplier tabs. TV is for the league admin. */
    public static final Set<SponsorshipType> CLUB_TYPES =
            EnumSet.of(SponsorshipType.SHIRT, SponsorshipType.STADIUM, SponsorshipType.ADVERTISING, SponsorshipType.KIT_SUPPLIER);

    private final SponsorshipContractRepository contractRepository;
    private final CommercialPaymentRepository paymentRepository;
    private final IncomeRepository incomeRepository;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final ImageStorageService storage;
    private final AuditService auditService;
    private final Clock clock;

    public CommercialService(SponsorshipContractRepository contractRepository, CommercialPaymentRepository paymentRepository,
                             IncomeRepository incomeRepository, ClubRepository clubRepository, UserRepository userRepository,
                             ImageStorageService storage, AuditService auditService, Clock clock) {
        this.contractRepository = contractRepository;
        this.paymentRepository = paymentRepository;
        this.incomeRepository = incomeRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.storage = storage;
        this.auditService = auditService;
        this.clock = clock;
    }

    /** Payments go through a gateway (today only the manual one). Unit tests keep the manual default. */
    private et.epl.payment.PaymentGateways payments = et.epl.payment.PaymentGateways.manualOnly();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPayments(et.epl.payment.PaymentGateways payments) {
        this.payments = payments;
    }

    // ===================================================================== schedule (pure logic)

    public record ScheduledPayment(LocalDate dueDate, BigDecimal amount) {
    }

    /**
     * The payment schedule of a contract. Due dates: the start date, then every 1 / 3 / 12 months while still
     * before the end date (ONCE = one payment on the start date). Each payment = value / n rounded DOWN to the
     * cent; the last payment gets the rest, so the total is exactly the value.
     * Example: QUARTERLY from 2026-07-01 to 2028-06-30 = 8 payments.
     */
    public static List<ScheduledPayment> schedule(BigDecimal value, LocalDate start, LocalDate end, PaymentSchedule schedule) {
        if (value == null || value.signum() <= 0) {
            throw new BusinessRuleException(Msg.t("error.commercial.theContractValueMustBe"));
        }
        if (!end.isAfter(start)) {
            throw new BusinessRuleException(Msg.t("error.commercial.theEndDateMustBe"));
        }
        int step = switch (schedule) {
            case ONCE -> 0;
            case MONTHLY -> 1;
            case QUARTERLY -> 3;
            case YEARLY -> 12;
        };
        List<LocalDate> dates = new ArrayList<>();
        if (step == 0) {
            dates.add(start);
        } else {
            for (int k = 0; start.plusMonths((long) k * step).isBefore(end); k++) {
                dates.add(start.plusMonths((long) k * step));
            }
        }
        int n = dates.size();
        BigDecimal part = value.divide(BigDecimal.valueOf(n), 2, RoundingMode.DOWN);
        BigDecimal last = value.subtract(part.multiply(BigDecimal.valueOf(n - 1L)));
        List<ScheduledPayment> payments = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            payments.add(new ScheduledPayment(dates.get(i), i == n - 1 ? last : part));
        }
        return payments;
    }

    /** SHIRT / STADIUM -> SPONSOR, KIT_SUPPLIER -> MERCHANDISE, ADVERTISING -> ADVERTISING, TV -> TV. */
    static IncomeSource incomeSourceFor(SponsorshipType type) {
        return switch (type) {
            case KIT_SUPPLIER -> IncomeSource.MERCHANDISE;
            case ADVERTISING -> IncomeSource.ADVERTISING;
            case TV -> IncomeSource.TV;
            default -> IncomeSource.SPONSOR;
        };
    }

    // ===================================================================== views

    public record PaymentView(Integer id, BigDecimal amount, LocalDate dueDate, LocalDate receivedDate, String reference,
                              boolean cancelled, boolean overdue, Integer incomeId, java.time.LocalDateTime distributedAt) {
    }

    public record ContractView(Integer id, String sponsorName, SponsorshipType type, BigDecimal value, LocalDate startDate,
                               LocalDate endDate, PaymentSchedule schedule, boolean hasDocument, LocalDate endedOn,
                               String endReason, BigDecimal received, BigDecimal remaining, BigDecimal percent,
                               LocalDate nextDue, long overdueCount, List<PaymentView> payments) {
        public boolean isEnded(LocalDate today) {
            return endedOn != null || endDate.isBefore(today);
        }
    }

    /** The club's contracts of some types, with totals calculated by MySQL. */
    @Transactional(readOnly = true)
    public List<ContractView> clubContracts(Integer clubId, Collection<SponsorshipType> types) {
        return views(contractRepository.findByClubIdAndTypeInOrderByStartDateDescIdDesc(clubId, types));
    }

    /** The league-wide TV contracts (club_id NULL). */
    @Transactional(readOnly = true)
    public List<ContractView> leagueTvContracts() {
        return views(contractRepository.findByClubIsNullAndTypeOrderByStartDateDescIdDesc(SponsorshipType.TV));
    }

    private List<ContractView> views(List<SponsorshipContract> contracts) {
        if (contracts.isEmpty()) {
            return List.of();
        }
        LocalDate today = LocalDate.now(clock);
        List<Integer> ids = contracts.stream().map(SponsorshipContract::getId).toList();
        Map<Integer, Object[]> sums = new HashMap<>();
        for (Object[] row : paymentRepository.summaries(ids, today)) {
            sums.put((Integer) row[0], row);
        }
        Map<Integer, List<PaymentView>> payments = new HashMap<>();
        for (CommercialPayment p : paymentRepository.findByContractIdInOrderByDueDateAscIdAsc(ids)) {
            payments.computeIfAbsent(p.getContract().getId(), k -> new ArrayList<>()).add(new PaymentView(p.getId(),
                    p.getAmount(), p.getDueDate(), p.getReceivedDate(), p.getReference(), Boolean.TRUE.equals(p.getIsCancelled()),
                    p.isOverdue(today), p.getIncome() == null ? null : p.getIncome().getId(), p.getDistributedAt()));
        }
        List<ContractView> views = new ArrayList<>();
        for (SponsorshipContract c : contracts) {
            Object[] s = sums.get(c.getId());
            BigDecimal received = s == null ? BigDecimal.ZERO : (BigDecimal) s[1];
            BigDecimal cancelled = s == null ? BigDecimal.ZERO : (BigDecimal) s[2];
            BigDecimal remaining = c.getValue().subtract(received).subtract(cancelled);
            views.add(new ContractView(c.getId(), c.getSponsorName(), c.getType(), c.getValue(), c.getStartDate(),
                    c.getEndDate(), c.getPaymentSchedule(), c.getDocumentUrl() != null, c.getEndedOn(), c.getEndReason(),
                    received, remaining, BudgetUsage.percent(received, c.getValue()),
                    s == null ? null : (LocalDate) s[3], s == null || s[4] == null ? 0 : ((Number) s[4]).longValue(),
                    List.copyOf(payments.getOrDefault(c.getId(), List.of()))));
        }
        return views;
    }

    // ===================================================================== create

    /** A director's sponsorship or kit supplier contract for his own club. */
    @Transactional
    public SponsorshipContract createClubContract(UserPrincipal director, ContractForm form, String ip) {
        requireRole(director, Role.DIRECTOR);
        if (!CLUB_TYPES.contains(form.getType())) {
            throw new BusinessRuleException(Msg.t("error.commercial.thisContractTypeCannotBe"));
        }
        return create(director.getClubId(), form, director.getId(), ip);
    }

    /** A league-wide TV contract (admin). */
    @Transactional
    public SponsorshipContract createLeagueTvContract(UserPrincipal admin, ContractForm form, String ip) {
        requireRole(admin, Role.ADMIN);
        form.setType(SponsorshipType.TV);
        return create(null, form, admin.getId(), ip);
    }

    private SponsorshipContract create(Integer clubId, ContractForm form, Integer userId, String ip) {
        List<ScheduledPayment> schedule = schedule(form.getValue(), form.getStartDate(), form.getEndDate(),
                form.getPaymentSchedule());
        String document = form.getDocument() != null && !form.getDocument().isEmpty()
                ? storage.storeDocument(form.getDocument()) : null;
        try {
            SponsorshipContract c = new SponsorshipContract();
            c.setClub(clubId == null ? null : clubRepository.getReferenceById(clubId));
            c.setSponsorName(form.getSponsorName().trim());
            c.setType(form.getType());
            c.setValue(form.getValue());
            c.setStartDate(form.getStartDate());
            c.setEndDate(form.getEndDate());
            c.setPaymentSchedule(form.getPaymentSchedule());
            c.setDocumentUrl(document);
            contractRepository.save(c);
            List<CommercialPayment> rows = new ArrayList<>();
            for (ScheduledPayment sp : schedule) {
                CommercialPayment p = new CommercialPayment();
                p.setContract(c);
                p.setAmount(sp.amount());
                p.setDueDate(sp.dueDate());
                rows.add(p);
            }
            paymentRepository.saveAll(rows);
            auditService.log(userId, AuditAction.CREATE, "sponsorship_contracts", c.getId(), null,
                    AuditJson.of("sponsor", c.getSponsorName(), "type", c.getType(), "value", c.getValue(),
                            "schedule", c.getPaymentSchedule(), "payments", rows.size(), "clubId", clubId), ip);
            return c;
        } catch (RuntimeException e) {
            storage.deleteReceipt(document);
            throw e;
        }
    }

    // ===================================================================== receive

    /**
     * Records that a payment arrived. For a club contract an income row is created and linked in the same
     * transaction; for league TV money no income is created here (that happens when it is distributed).
     */
    @Transactional
    public void receive(Integer paymentId, UserPrincipal user, PaymentReceivedForm form, String ip) {
        CommercialPayment p = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.commercial.paymentNotFound")));
        SponsorshipContract c = p.getContract();
        checkAccess(c, user);
        if (p.isReceived()) {
            throw new BusinessRuleException(Msg.t("error.commercial.thisPaymentWasAlreadyReceived", p.getReceivedDate()));
        }
        if (Boolean.TRUE.equals(p.getIsCancelled())) {
            throw new BusinessRuleException(Msg.t("error.commercial.thisPaymentWasCancelledBecause"));
        }
        if (form.getReceivedDate().isAfter(LocalDate.now(clock))) {
            throw new BusinessRuleException(Msg.t("error.commercial.theReceivedDateCannotBe"));
        }
        et.epl.payment.PaymentResult paid = payments.process(new et.epl.payment.PaymentRequest(
                et.epl.payment.PaymentRequest.PaymentPurpose.COMMERCIAL, paymentId, c.getClub() == null ? null : c.getClub().getId(),
                p.getAmount(), null, form.getReference().trim(), form.getReceivedDate(), c.getSponsorName()));
        String reference = paid.reference() == null ? form.getReference().trim() : paid.reference();

        Income income = null;
        if (c.getClub() != null) {
            income = new Income();
            income.setClub(c.getClub());
            income.setSource(incomeSourceFor(c.getType()));
            income.setAmount(p.getAmount());
            income.setDate(form.getReceivedDate());
            income.setReference(reference);
            income.setDescription(truncate(c.getSponsorName() + " - contract #" + c.getId() + " payment due " + p.getDueDate(), 255));
            income.setRecordedBy(userRepository.getReferenceById(user.getId()));
            incomeRepository.saveAndFlush(income);
        }
        if (paymentRepository.markReceived(paymentId, form.getReceivedDate(), reference, income) == 0) {
            // someone recorded it a moment ago: the whole transaction (also the income) is rolled back
            throw new BusinessRuleException(Msg.t("error.commercial.thisPaymentWasAlreadyReceived2"));
        }
        auditService.log(user.getId(), AuditAction.UPDATE, "commercial_payments", paymentId,
                AuditJson.of("received", false),
                AuditJson.of("received", true, "date", form.getReceivedDate(), "reference", reference,
                        "amount", p.getAmount(), "incomeId", income == null ? null : income.getId(),
                        "gateway", paid.gateway()), ip);
        if (income != null) {
            auditService.log(user.getId(), AuditAction.CREATE, "incomes", income.getId(), null,
                    AuditJson.of("source", income.getSource(), "amount", income.getAmount(), "commercialPaymentId", paymentId), ip);
        }
    }

    // ===================================================================== end early

    @Transactional
    public void endEarly(Integer contractId, UserPrincipal user, String reason, String ip) {
        SponsorshipContract c = contractRepository.findById(contractId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.commercial.contractNotFound")));
        checkAccess(c, user);
        String cleanReason = reason == null ? "" : reason.trim();
        if (cleanReason.isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.commercial.aReasonIsRequiredTo"));
        }
        LocalDate today = LocalDate.now(clock);
        if (c.getEndedOn() != null || c.getEndDate().isBefore(today)) {
            throw new BusinessRuleException(Msg.t("error.commercial.thisContractHasAlreadyEnded"));
        }
        c.setEndedOn(today);
        c.setEndReason(cleanReason);
        contractRepository.saveAndFlush(c);
        int cancelled = paymentRepository.cancelAfter(contractId, today);
        auditService.log(user.getId(), AuditAction.UPDATE, "sponsorship_contracts", contractId,
                AuditJson.of("endDate", c.getEndDate()),
                AuditJson.of("endedOn", today, "reason", cleanReason, "paymentsCancelled", cancelled), ip);
    }

    // ===================================================================== document

    @Transactional(readOnly = true)
    public ExpenseService.ReceiptFile document(Integer contractId, UserPrincipal user) {
        SponsorshipContract c = contractRepository.findById(contractId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.commercial.contractNotFound")));
        boolean oversight = user.getRole() == Role.ADMIN || user.getRole() == Role.GOVERNMENT;
        boolean ownClub = c.getClub() != null && user.getRole() == Role.DIRECTOR && c.getClub().getId().equals(user.getClubId());
        boolean leagueTvForDirector = c.getClub() == null && user.getRole() == Role.DIRECTOR;
        if (!oversight && !ownClub && !leagueTvForDirector) {
            throw new AccessDeniedException("Not allowed to see this contract");
        }
        if (c.getDocumentUrl() == null) {
            throw new BusinessRuleException(Msg.t("error.commercial.thisContractHasNoSigned"));
        }
        return new ExpenseService.ReceiptFile(storage.loadReceipt(c.getDocumentUrl()), "application/pdf",
                "contract-" + c.getId() + ".pdf");
    }

    // ===================================================================== helpers

    /** Club contracts: only a DIRECTOR of that club. League contracts (club NULL): only ADMIN. */
    private static void checkAccess(SponsorshipContract c, UserPrincipal user) {
        if (c.getClub() == null) {
            requireRole(user, Role.ADMIN);
        } else if (user.getRole() != Role.DIRECTOR || !c.getClub().getId().equals(user.getClubId())) {
            throw new AccessDeniedException("Contract of another club");
        }
    }

    private static void requireRole(UserPrincipal user, Role role) {
        if (user.getRole() != role) {
            throw new AccessDeniedException("Only " + role + " can do this");
        }
    }

    static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
