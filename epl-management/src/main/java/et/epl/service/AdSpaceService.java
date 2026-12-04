package et.epl.service;

import et.epl.dto.AdSaleForm;
import et.epl.dto.AdSpaceForm;
import et.epl.dto.PaymentReceivedForm;
import et.epl.entity.AdSpace;
import et.epl.entity.Income;
import et.epl.entity.enums.AdLocation;
import et.epl.entity.enums.AdSpaceStatus;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.IncomeSource;
import et.epl.repository.AdSpaceRepository;
import et.epl.repository.ClubRepository;
import et.epl.repository.IncomeRepository;
import et.epl.repository.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * Advertising spaces of a club. A space is AVAILABLE or SOLD; when the sale period has ended it is shown as
 * "Expired - available again" and can be sold again. Each sale's payment is recorded once (creates an ADVERTISING income).
 */
@Service
public class AdSpaceService {

    private final AdSpaceRepository adSpaceRepository;
    private final IncomeRepository incomeRepository;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;
    private final Clock clock;

    public AdSpaceService(AdSpaceRepository adSpaceRepository, IncomeRepository incomeRepository,
                          ClubRepository clubRepository, UserRepository userRepository, AuditService auditService, Clock clock) {
        this.adSpaceRepository = adSpaceRepository;
        this.incomeRepository = incomeRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.auditService = auditService;
        this.clock = clock;
    }

    /** displayStatus: AVAILABLE, SOLD or EXPIRED (sold, but the period is over). */
    public record AdSpaceView(Integer id, AdLocation location, BigDecimal price, String displayStatus, String buyer,
                              BigDecimal soldPrice, LocalDate soldFrom, LocalDate soldUntil, boolean paid,
                              boolean canSell, boolean canRecordPayment) {
    }

    @Transactional(readOnly = true)
    public List<AdSpaceView> list(Integer clubId) {
        LocalDate today = LocalDate.now(clock);
        return adSpaceRepository.findByClubIdOrderByLocationAscIdAsc(clubId).stream().map(a -> {
            boolean sold = a.getStatus() == AdSpaceStatus.SOLD;
            boolean expired = a.isExpired(today);
            String status = !sold ? "AVAILABLE" : (expired ? "EXPIRED" : "SOLD");
            return new AdSpaceView(a.getId(), a.getLocation(), a.getPrice(), status, a.getBuyer(), a.getSoldPrice(),
                    a.getSoldFrom(), a.getSoldUntil(), a.getIncome() != null, !sold || expired, sold && a.getIncome() == null);
        }).toList();
    }

    @Transactional
    public AdSpace create(Integer clubId, Integer userId, AdSpaceForm form, String ip) {
        AdSpace a = new AdSpace();
        a.setClub(clubRepository.getReferenceById(clubId));
        a.setLocation(form.getLocation());
        a.setPrice(form.getPrice());
        a.setStatus(AdSpaceStatus.AVAILABLE);
        adSpaceRepository.save(a);
        auditService.log(userId, AuditAction.CREATE, "ad_spaces", a.getId(), null,
                AuditJson.of("location", a.getLocation(), "price", a.getPrice()), ip);
        return a;
    }

    /** Sell an AVAILABLE space, or an EXPIRED one again (a new sale: its payment is not recorded yet). */
    @Transactional
    public void sell(Integer adSpaceId, Integer clubId, Integer userId, AdSaleForm form, String ip) {
        AdSpace a = get(adSpaceId, clubId);
        LocalDate today = LocalDate.now(clock);
        if (a.getStatus() == AdSpaceStatus.SOLD && !a.isExpired(today)) {
            throw new BusinessRuleException(Msg.t("error.adSpace.thisSpaceIsSoldUntil", a.getSoldUntil()));
        }
        if (a.getStatus() == AdSpaceStatus.SOLD && a.getIncome() == null) {
            throw new BusinessRuleException(Msg.t("error.adSpace.recordThePaymentOfThe"));
        }
        String old = AuditJson.of("status", a.getStatus(), "buyer", a.getBuyer(), "soldUntil", a.getSoldUntil());
        a.setBuyer(form.getBuyer().trim());
        a.setSoldPrice(form.getSoldPrice());
        a.setSoldFrom(form.getSoldFrom());
        a.setSoldUntil(form.getSoldUntil());
        a.setStatus(AdSpaceStatus.SOLD);
        a.setIncome(null);
        adSpaceRepository.save(a);
        auditService.log(userId, AuditAction.UPDATE, "ad_spaces", adSpaceId, old,
                AuditJson.of("status", "SOLD", "buyer", a.getBuyer(), "soldPrice", a.getSoldPrice(),
                        "soldFrom", a.getSoldFrom(), "soldUntil", a.getSoldUntil()), ip);
    }

    /** The buyer paid: creates ONE ADVERTISING income for the current sale. */
    @Transactional
    public void recordPayment(Integer adSpaceId, Integer clubId, Integer userId, PaymentReceivedForm form, String ip) {
        AdSpace a = get(adSpaceId, clubId);
        if (a.getStatus() != AdSpaceStatus.SOLD) {
            throw new BusinessRuleException(Msg.t("error.adSpace.onlyASoldSpaceCan"));
        }
        if (a.getIncome() != null) {
            throw new BusinessRuleException(Msg.t("error.adSpace.thePaymentForThisSale"));
        }
        if (form.getReceivedDate().isAfter(LocalDate.now(clock))) {
            throw new BusinessRuleException(Msg.t("error.adSpace.theReceivedDateCannotBe"));
        }
        Income income = new Income();
        income.setClub(a.getClub());
        income.setSource(IncomeSource.ADVERTISING);
        income.setAmount(a.getSoldPrice());
        income.setDate(form.getReceivedDate());
        income.setReference(form.getReference().trim());
        income.setDescription(CommercialService.truncate("Ad space " + a.getLocation() + " - " + a.getBuyer()
                + " (" + a.getSoldFrom() + " to " + a.getSoldUntil() + ")", 255));
        income.setRecordedBy(userRepository.getReferenceById(userId));
        incomeRepository.saveAndFlush(income);
        if (adSpaceRepository.linkPayment(adSpaceId, income, AdSpaceStatus.SOLD) == 0) {
            throw new BusinessRuleException(Msg.t("error.adSpace.thePaymentForThisSale"));
        }
        auditService.log(userId, AuditAction.CREATE, "incomes", income.getId(), null,
                AuditJson.of("source", "ADVERTISING", "amount", income.getAmount(), "adSpaceId", adSpaceId,
                        "reference", income.getReference()), ip);
    }

    private AdSpace get(Integer id, Integer clubId) {
        AdSpace a = adSpaceRepository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.adSpace.adSpaceNotFound")));
        if (!a.getClub().getId().equals(clubId)) {
            throw new AccessDeniedException("Ad space of another club");
        }
        return a;
    }
}
