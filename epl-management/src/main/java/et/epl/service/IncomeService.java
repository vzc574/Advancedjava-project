package et.epl.service;

import et.epl.dto.IncomeForm;
import et.epl.entity.Income;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.IncomeSource;
import et.epl.repository.ClubRepository;
import et.epl.repository.IncomeRepository;
import et.epl.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Club income. incomes is INSERT ONLY: there is no edit or delete. A wrong row is cancelled by a
 * REVERSAL row (same positive amount, isReversal = true, pointing to the wrong row, with a reason).
 * Totals = normal rows minus reversals. A row can be reversed once; a reversal cannot be reversed.
 */
@Service
public class IncomeService {

    private final IncomeRepository incomeRepository;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;
    private final Clock clock;

    public IncomeService(IncomeRepository incomeRepository, ClubRepository clubRepository,
                         UserRepository userRepository, AuditService auditService, Clock clock) {
        this.incomeRepository = incomeRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.auditService = auditService;
        this.clock = clock;
    }

    /** The income page: rows, which rows are reversed, totals per source and the grand total (net). */
    public record IncomeList(List<Income> rows, Set<Integer> reversedIds, Map<IncomeSource, BigDecimal> totals,
                             BigDecimal grandTotal) {
    }

    @Transactional(readOnly = true)
    public IncomeList list(Integer clubId, IncomeSource source, LocalDate from, LocalDate to) {
        List<Income> rows = incomeRepository.search(clubId, source, from, to);
        Map<IncomeSource, BigDecimal> totals = new EnumMap<>(IncomeSource.class);
        BigDecimal grand = BigDecimal.ZERO;
        for (Income i : rows) {
            totals.merge(i.getSource(), i.getSignedAmount(), BigDecimal::add);
            grand = grand.add(i.getSignedAmount());
        }
        return new IncomeList(rows, incomeRepository.findReversedIds(clubId), totals, grand);
    }

    /** Saves a new income for the director's club. */
    @Transactional
    public Income record(Integer clubId, Integer userId, IncomeForm form, String ip) {
        if (form.getDate().isAfter(LocalDate.now(clock))) {
            throw new BusinessRuleException(Msg.t("error.income.theDateCannotBeIn"));
        }
        Income income = new Income();
        income.setClub(clubRepository.getReferenceById(clubId));
        income.setSource(form.getSource());
        income.setAmount(form.getAmount());
        income.setDate(form.getDate());
        income.setReference(form.getReference().trim());
        income.setDescription(blankToNull(form.getDescription()));
        income.setRecordedBy(userRepository.getReferenceById(userId));
        incomeRepository.save(income);

        auditService.log(userId, AuditAction.CREATE, "incomes", income.getId(), null,
                AuditJson.of("source", income.getSource(), "amount", income.getAmount(), "date", income.getDate(),
                        "reference", income.getReference()), ip);
        return income;
    }

    /** One income, only if it belongs to the given club (else 403). */
    @Transactional(readOnly = true)
    public Income getForClub(Integer id, Integer clubId) {
        Income income = incomeRepository.findById(id)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.income.incomeRecordNotFound")));
        if (!income.getClub().getId().equals(clubId)) {
            throw new AccessDeniedException("Income of another club");
        }
        return income;
    }

    @Transactional(readOnly = true)
    public boolean isReversed(Integer incomeId) {
        return incomeRepository.existsByReversesIncomeId(incomeId);
    }

    /** Cancels a wrong income by inserting a reversal row. */
    @Transactional
    public Income reverse(Integer incomeId, Integer clubId, Integer userId, String reason, String ip) {
        Income original = getForClub(incomeId, clubId);
        if (Boolean.TRUE.equals(original.getIsReversal())) {
            throw new BusinessRuleException(Msg.t("error.income.aReversalCannotBeReversed"));
        }
        if (incomeRepository.existsByReversesIncomeId(incomeId)) {
            throw new BusinessRuleException(Msg.t("error.income.thisIncomeHasAlreadyBeen"));
        }
        String cleanReason = reason == null ? "" : reason.trim();
        if (cleanReason.isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.income.aReasonIsRequired"));
        }

        Income reversal = new Income();
        reversal.setClub(original.getClub());
        reversal.setSource(original.getSource());
        reversal.setAmount(original.getAmount());          // positive; isReversal makes it count as minus
        reversal.setDate(LocalDate.now(clock));
        reversal.setReference("REV-" + original.getId());
        reversal.setDescription("Reversal of income #" + original.getId());
        reversal.setRecordedBy(userRepository.getReferenceById(userId));
        reversal.setIsReversal(Boolean.TRUE);
        reversal.setReversesIncome(original);
        reversal.setReversalReason(cleanReason);
        try {
            incomeRepository.saveAndFlush(reversal);
        } catch (DataIntegrityViolationException e) {
            // UNIQUE(reverses_income_id): someone reversed it a moment ago
            throw new BusinessRuleException(Msg.t("error.income.thisIncomeHasAlreadyBeen"));
        }

        auditService.log(userId, AuditAction.CREATE, "incomes", reversal.getId(),
                AuditJson.of("incomeId", original.getId(), "amount", original.getAmount()),
                AuditJson.of("reversal", true, "reversesIncomeId", original.getId(), "amount", original.getAmount(),
                        "reason", cleanReason), ip);
        return reversal;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
