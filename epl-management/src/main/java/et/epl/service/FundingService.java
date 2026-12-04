package et.epl.service;

import et.epl.dto.FundingCorrectionForm;
import et.epl.dto.FundingForm;
import et.epl.entity.Club;
import et.epl.entity.GovernmentFunding;
import et.epl.entity.enums.AuditAction;
import et.epl.repository.ClubRepository;
import et.epl.repository.GovernmentFundingRepository;
import et.epl.repository.OversightQueries;
import et.epl.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * government/funding: government_funding is INSERT ONLY. A wrong row is fixed by a correcting row with a NEGATIVE amount
 * that points to it (corrects_funding_id) and has a note. A row and its corrections can never go below 0.
 * Also the history totals and the reconciliation with the clubs' GOVERNMENT income.
 */
@Service
public class FundingService {

    private final GovernmentFundingRepository fundingRepository;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final OversightQueries queries;
    private final AuditService auditService;
    private final Clock clock;

    public FundingService(GovernmentFundingRepository fundingRepository, ClubRepository clubRepository,
                          UserRepository userRepository, OversightQueries queries, AuditService auditService, Clock clock) {
        this.fundingRepository = fundingRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.queries = queries;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public GovernmentFunding record(FundingForm form, Integer userId, String ip) {
        Club club = clubRepository.findById(form.getClubId()).orElseThrow(() -> new BusinessRuleException(Msg.t("error.funding.clubNotFound")));
        if (form.getDate().isAfter(LocalDate.now(clock))) {
            throw new BusinessRuleException(Msg.t("error.funding.theFundingDateCannotBe"));
        }
        GovernmentFunding g = new GovernmentFunding();
        g.setClub(club);
        g.setAmount(form.getAmount());
        g.setDate(form.getDate());
        g.setBudgetYear(form.getBudgetYear().trim());
        g.setPurpose(form.getPurpose().trim());
        g.setRecordedBy(userRepository.getReferenceById(userId));
        fundingRepository.save(g);
        auditService.log(userId, AuditAction.CREATE, "government_funding", g.getId(), null,
                AuditJson.of("club", club.getName(), "amount", g.getAmount(), "date", g.getDate(), "budgetYear", g.getBudgetYear(),
                        "purpose", g.getPurpose()), ip);
        return g;
    }

    /** A correcting row: negative, for an original row, at most the original's net amount (never below 0). */
    @Transactional
    public GovernmentFunding correct(FundingCorrectionForm form, Integer userId, String ip) {
        GovernmentFunding original = fundingRepository.findById(form.getFundingId())
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.funding.fundingRowNotFound")));
        if (original.getCorrectsFunding() != null) {
            throw new BusinessRuleException(Msg.t("error.funding.rowIsItselfACorrection", original.getId(), original.getCorrectsFunding().getId()));
        }
        if (form.getAmount().signum() >= 0) {
            throw new BusinessRuleException(Msg.t("error.funding.aCorrectionIsANegative"));
        }
        BigDecimal net = original.getAmount().add(fundingRepository.sumCorrectionsOf(original.getId()));
        checkCorrection(net, form.getAmount());
        GovernmentFunding g = new GovernmentFunding();
        g.setClub(original.getClub());
        g.setAmount(form.getAmount());
        g.setDate(LocalDate.now(clock));
        g.setBudgetYear(original.getBudgetYear());
        g.setPurpose("Correction of funding #" + original.getId());
        g.setNote(form.getNote().trim());
        g.setCorrectsFunding(original);
        g.setRecordedBy(userRepository.getReferenceById(userId));
        fundingRepository.save(g);
        auditService.log(userId, AuditAction.CREATE, "government_funding", g.getId(), AuditJson.of("correctsId", original.getId(),
                        "netBefore", net),
                AuditJson.of("club", original.getClub().getName(), "amount", g.getAmount(), "netAfter", net.add(g.getAmount()),
                        "note", g.getNote()), ip);
        return g;
    }

    /** The net amount of a row after all corrections may not go below 0. */
    static void checkCorrection(BigDecimal netBefore, BigDecimal correction) {
        if (netBefore.add(correction).signum() < 0) {
            throw new BusinessRuleException(Msg.t("error.funding.theCorrectionIsLargerThan", Money.format(correction), Money.format(netBefore)));
        }
    }

    @Transactional(readOnly = true)
    public List<GovernmentFunding> history(Integer clubId, String budgetYear) {
        return fundingRepository.search(clubId, budgetYear == null || budgetYear.isBlank() ? null : budgetYear.trim());
    }

    @Transactional(readOnly = true)
    public List<String> budgetYears() {
        return fundingRepository.findBudgetYears();
    }

    /** Totals of the shown rows (corrections included, so they are net amounts). */
    public record Totals(BigDecimal total, Map<String, BigDecimal> perClub, Map<String, BigDecimal> perBudgetYear,
                         BigDecimal corrections) {
    }

    public static Totals totals(List<GovernmentFunding> rows) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal corrections = BigDecimal.ZERO;
        Map<String, BigDecimal> perClub = new TreeMap<>();
        Map<String, BigDecimal> perYear = new TreeMap<>();
        for (GovernmentFunding g : rows) {
            total = total.add(g.getAmount());
            if (g.getAmount().signum() < 0) {
                corrections = corrections.add(g.getAmount());
            }
            perClub.merge(g.getClub().getName(), g.getAmount(), BigDecimal::add);
            perYear.merge(g.getBudgetYear(), g.getAmount(), BigDecimal::add);
        }
        return new Totals(total, perClub, perYear, corrections);
    }

    public List<OversightQueries.Reconciliation> reconciliation() {
        return queries.reconciliation(null);
    }
}
