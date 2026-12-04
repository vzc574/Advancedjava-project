package et.epl.service;

import et.epl.dto.WagePaymentForm;
import et.epl.entity.Contract;
import et.epl.entity.WagePayment;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ContractStatus;
import et.epl.entity.enums.PaymentMethod;
import et.epl.entity.enums.WageStatus;
import et.epl.repository.ContractRepository;
import et.epl.repository.WagePaymentRepository;
import et.epl.repository.WagePaymentRepository.UnpaidWagesSummary;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Wages: monthly payroll rows and the payments recorded against them.
 *
 * RULES
 * - amount_paid never goes above amount_due; partial payments add up.
 * - a reference is required for BANK, TELEBIRR and CHAPA.
 * - the status is CALCULATED here (never chosen by the user):
 *     nothing paid -> UNPAID, partly paid -> PARTIAL,
 *     fully paid on or before the last day of that month -> PAID, fully paid after it -> LATE.
 * - the row keeps the date, method and reference of the LATEST payment; every single payment is
 *   also written to the audit log.
 */
@Service
public class WagePaymentService {

    private static final Set<PaymentMethod> NEEDS_REFERENCE =
            EnumSet.of(PaymentMethod.BANK, PaymentMethod.TELEBIRR, PaymentMethod.CHAPA);

    private final WagePaymentRepository wagePaymentRepository;
    private final ContractRepository contractRepository;
    private final AuditService auditService;
    private final Clock clock;

    public WagePaymentService(WagePaymentRepository wagePaymentRepository, ContractRepository contractRepository,
                              AuditService auditService, Clock clock) {
        this.wagePaymentRepository = wagePaymentRepository;
        this.contractRepository = contractRepository;
        this.auditService = auditService;
        this.clock = clock;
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

    public record PayrollResult(YearMonth month, int created, int skipped) {
    }

    /** The status rule. month = first day of the wage month; lastPaymentDate = date of the latest payment. */
    public static WageStatus calculateStatus(BigDecimal amountDue, BigDecimal amountPaid, LocalDate month,
                                             LocalDate lastPaymentDate) {
        if (amountPaid == null || amountPaid.signum() == 0) {
            return WageStatus.UNPAID;
        }
        if (amountPaid.compareTo(amountDue) < 0) {
            return WageStatus.PARTIAL;
        }
        LocalDate lastDayOfMonth = YearMonth.from(month).atEndOfMonth();
        return lastPaymentDate.isAfter(lastDayOfMonth) ? WageStatus.LATE : WageStatus.PAID;
    }

    // ------------------------------------------------------------------ director/wages

    /** All wage rows of a club for one month. onlyUnpaid = only rows with money still owed. */
    @Transactional(readOnly = true)
    public List<WagePayment> month(Integer clubId, YearMonth month, boolean onlyUnpaid) {
        List<WagePayment> rows = wagePaymentRepository.findMonthForClub(clubId, month.atDay(1));
        if (onlyUnpaid) {
            rows = rows.stream().filter(w -> remaining(w).signum() > 0).toList();
        }
        return rows;
    }

    /** One wage row, only if it belongs to the given club (else 403). */
    @Transactional(readOnly = true)
    public WagePayment getForClub(Integer id, Integer clubId) {
        WagePayment wage = wagePaymentRepository.findById(id)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.wagePayment.wageRecordNotFound")));
        if (!wage.getContract().getClub().getId().equals(clubId)) {
            throw new AccessDeniedException("Wage record of another club");
        }
        wage.getContract().getPlayer().getFirstName();   // load for the page
        return wage;
    }

    public static BigDecimal remaining(WagePayment w) {
        return w.getAmountDue().subtract(w.getAmountPaid() == null ? BigDecimal.ZERO : w.getAmountPaid());
    }

    /** Records one payment (full or partial) against a wage row of the director's club. */
    @Transactional
    public WagePayment recordPayment(Integer wageId, Integer clubId, Integer userId, WagePaymentForm form, String ip) {
        WagePayment wage = getForClub(wageId, clubId);
        LocalDate today = LocalDate.now(clock);

        if (form.getPaymentDate().isAfter(today)) {
            throw new BusinessRuleException(Msg.t("error.wagePayment.thePaymentDateCannotBe"));
        }
        String reference = form.getReference() == null ? "" : form.getReference().trim();
        if (NEEDS_REFERENCE.contains(form.getMethod()) && reference.isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.wagePayment.aReferenceIsRequiredFor", form.getMethod()));
        }
        BigDecimal remaining = remaining(wage);
        if (remaining.signum() <= 0) {
            throw new BusinessRuleException(Msg.t("error.wagePayment.thisWageIsAlreadyFully"));
        }
        if (form.getAmount().compareTo(remaining) > 0) {
            throw new BusinessRuleException(Msg.t("error.wagePayment.tooMuchOnlyIsStill", Money.format(remaining)));
        }

        var player = wage.getContract().getPlayer();
        et.epl.payment.PaymentResult paid = payments.process(new et.epl.payment.PaymentRequest(
                et.epl.payment.PaymentRequest.PaymentPurpose.WAGE, wage.getId(), clubId, form.getAmount(), form.getMethod(),
                reference.isEmpty() ? null : reference, form.getPaymentDate(), player.getFirstName() + " " + player.getLastName()));

        String oldJson = AuditJson.of("amountPaid", wage.getAmountPaid(), "status", wage.getStatus());
        BigDecimal newPaid = wage.getAmountPaid().add(form.getAmount());
        wage.setAmountPaid(newPaid);
        wage.setPaymentDate(form.getPaymentDate());
        wage.setPaymentMethod(form.getMethod());
        wage.setPaymentReference(paid.reference());
        wage.setStatus(calculateStatus(wage.getAmountDue(), newPaid, wage.getMonth(), form.getPaymentDate()));
        wagePaymentRepository.save(wage);

        auditService.log(userId, AuditAction.UPDATE, "wage_payments", wage.getId(), oldJson,
                AuditJson.of("payment", form.getAmount(), "amountPaid", newPaid, "status", wage.getStatus(),
                        "method", form.getMethod(), "reference", wage.getPaymentReference(),
                        "paymentDate", form.getPaymentDate(), "gateway", paid.gateway()), ip);
        domainEvents.publishEvent(new et.epl.event.SalaryPaidEvent(wage.getId(), player.getId(),
                player.getFirstName() + " " + player.getLastName(), clubId, wage.getMonth(), form.getAmount(), remaining(wage),
                wage.getStatus().name(), userId));
        return wage;
    }

    // ------------------------------------------------------------------ payroll

    /**
     * Creates one UNPAID row per ACTIVE contract running in the month (amount_due = monthly_wage).
     * Safe to run any number of times: existing (contract, month) rows are skipped.
     *
     * @param clubId null = all clubs (the scheduler); a director passes his own club
     * @param userId null when the scheduler runs it
     */
    @Transactional
    public PayrollResult generatePayroll(YearMonth month, Integer clubId, Integer userId, String ip) {
        LocalDate first = month.atDay(1);
        List<Contract> contracts = contractRepository.findRunningInMonth(ContractStatus.ACTIVE, first,
                month.atEndOfMonth(), clubId);
        int created = 0;
        for (Contract c : contracts) {
            created += wagePaymentRepository.insertIfMissing(c.getId(), first, c.getMonthlyWage());
        }
        PayrollResult result = new PayrollResult(month, created, contracts.size() - created);
        auditService.log(userId, AuditAction.CREATE, "wage_payments", null, null,
                AuditJson.of("payroll", month.toString(), "clubId", clubId == null ? "ALL" : clubId,
                        "created", result.created(), "skipped", result.skipped()), ip);
        return result;
    }

    // ------------------------------------------------------------------ player/player-payments

    @Transactional(readOnly = true)
    public List<WagePayment> history(Integer playerId) {
        return wagePaymentRepository.findByContractPlayerIdOrderByMonthDesc(playerId);
    }

    /** Total owed and months unpaid (view v_unpaid_wages). */
    @Transactional(readOnly = true)
    public UnpaidWagesSummary unpaid(Integer playerId) {
        return wagePaymentRepository.unpaidSummary(playerId);
    }
}
