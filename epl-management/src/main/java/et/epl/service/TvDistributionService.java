package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.dto.StandingRow;
import et.epl.entity.CommercialPayment;
import et.epl.entity.Income;
import et.epl.entity.TvDistribution;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.IncomeSource;
import et.epl.entity.enums.SponsorshipType;
import et.epl.repository.ClubRepository;
import et.epl.repository.CommercialPaymentRepository;
import et.epl.repository.IncomeRepository;
import et.epl.repository.TvDistributionRepository;
import et.epl.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Shares a received league TV payment between all clubs.
 * <pre>
 * equal pool       = payment x app.tv.equal-share-percent / 100      -> the same amount for every club
 * performance pool = payment - equal pool                            -> by current league position (v_standings):
 *     with n clubs, 1st place gets n points, 2nd n-1 ... last 1 point; a club's share = pool x points / total points.
 *     (If no match has been played yet, every club gets 1 point: the pool is shared equally.)
 * Every share is rounded DOWN to the cent; the few cents left over go to the 1st placed club,
 * so the shares always add up to the payment EXACTLY.
 * </pre>
 * One income row (source TV) per club and one tv_distributions row per club, all in ONE transaction;
 * a payment can be distributed only once (conditional UPDATE + UNIQUE(payment_id, club_id)).
 */
@Service
public class TvDistributionService {

    private final CommercialPaymentRepository paymentRepository;
    private final TvDistributionRepository distributionRepository;
    private final IncomeRepository incomeRepository;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final StandingsService standingsService;
    private final AuditService auditService;
    private final PublicCacheService cacheService;
    private final AppProperties app;
    private final SettingsService settings;
    private final Clock clock;

    public TvDistributionService(CommercialPaymentRepository paymentRepository, TvDistributionRepository distributionRepository,
                                 IncomeRepository incomeRepository, ClubRepository clubRepository, UserRepository userRepository,
                                 StandingsService standingsService, AuditService auditService, PublicCacheService cacheService,
                                 AppProperties app, SettingsService settings, Clock clock) {
        this.paymentRepository = paymentRepository;
        this.distributionRepository = distributionRepository;
        this.incomeRepository = incomeRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.standingsService = standingsService;
        this.auditService = auditService;
        this.cacheService = cacheService;
        this.app = app;
        this.settings = settings;
        this.clock = clock;
    }

    /** A club in the table, in table order (position 1 first). */
    public record ClubPosition(Integer clubId, String clubName, int position, int played) {
    }

    public record Share(Integer clubId, String clubName, int position, int points, BigDecimal equalShare,
                        BigDecimal performanceShare, BigDecimal total) {
    }

    public record Preview(Integer paymentId, String contractName, BigDecimal amount, LocalDate receivedDate,
                          LocalDateTime distributedAt, int equalPercent, int performancePercent, List<Share> shares,
                          boolean canDistribute, String reason) {
    }

    /** The split (pure logic, see the class comment). table must be in league order. */
    public static List<Share> split(BigDecimal amount, int equalPercent, List<ClubPosition> table) {
        int n = table.size();
        if (n == 0) {
            throw new BusinessRuleException(Msg.t("error.tvDistribution.thereAreNoClubsTo"));
        }
        if (equalPercent < 0 || equalPercent > 100) {
            throw new BusinessRuleException(Msg.t("error.tvDistribution.appTvEqualSharePercent"));
        }
        BigDecimal equalPool = amount.multiply(BigDecimal.valueOf(equalPercent)).divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
        BigDecimal performancePool = amount.subtract(equalPool);
        BigDecimal equalEach = equalPool.divide(BigDecimal.valueOf(n), 2, RoundingMode.DOWN);
        boolean anyPlayed = table.stream().anyMatch(c -> c.played() > 0);

        int totalPoints = 0;
        int[] points = new int[n];
        for (int i = 0; i < n; i++) {
            points[i] = anyPlayed ? n - i : 1;
            totalPoints += points[i];
        }
        List<Share> shares = new ArrayList<>();
        BigDecimal given = BigDecimal.ZERO;
        for (int i = 0; i < n; i++) {
            BigDecimal perf = performancePool.multiply(BigDecimal.valueOf(points[i]))
                    .divide(BigDecimal.valueOf(totalPoints), 2, RoundingMode.DOWN);
            ClubPosition c = table.get(i);
            shares.add(new Share(c.clubId(), c.clubName(), c.position(), points[i], equalEach, perf, equalEach.add(perf)));
            given = given.add(equalEach).add(perf);
        }
        BigDecimal rest = amount.subtract(given);              // a few cents at most
        Share first = shares.get(0);
        shares.set(0, new Share(first.clubId(), first.clubName(), first.position(), first.points(), first.equalShare(),
                first.performanceShare().add(rest), first.total().add(rest)));
        return shares;
    }

    @Transactional(readOnly = true)
    public Preview preview(Integer paymentId) {
        CommercialPayment p = leaguePayment(paymentId);
        String reason = null;
        if (p.getReceivedDate() == null) {
            reason = "Record the payment as received first.";
        } else if (p.getDistributedAt() != null || distributionRepository.existsByPaymentId(paymentId)) {
            reason = "This payment has already been distributed.";
        }
        List<Share> shares = reason == null || p.getDistributedAt() == null
                ? split(p.getAmount(), app.tv().equalSharePercent(), currentTable()) : List.of();
        if (p.getDistributedAt() != null) {
            shares = distributionRepository.findByPaymentIdOrderByLeaguePositionAsc(paymentId).stream()
                    .map(d -> new Share(d.getClub().getId(), d.getClub().getName(), d.getLeaguePosition(), 0,
                            d.getEqualShare(), d.getPerformanceShare(), d.getAmount())).toList();
        }
        return new Preview(paymentId, p.getContract().getSponsorName(), p.getAmount(), p.getReceivedDate(),
                p.getDistributedAt(), app.tv().equalSharePercent(), 100 - app.tv().equalSharePercent(), shares,
                reason == null, reason);
    }

    /** One club's TV shares (director TV tab), newest first. */
    public record ClubShare(Integer paymentId, String contractName, LocalDate receivedDate, int position,
                            BigDecimal equalShare, BigDecimal performanceShare, BigDecimal amount) {
    }

    @Transactional(readOnly = true)
    public List<ClubShare> clubShares(Integer clubId) {
        return distributionRepository.findByClubIdOrderByCreatedAtDesc(clubId).stream()
                .map(d -> new ClubShare(d.getPayment().getId(), d.getPayment().getContract().getSponsorName(),
                        d.getPayment().getReceivedDate(), d.getLeaguePosition(), d.getEqualShare(), d.getPerformanceShare(),
                        d.getAmount())).toList();
    }

    /** Creates the incomes and distribution rows. Returns the number of clubs paid. */
    @Transactional
    public int distribute(Integer paymentId, Integer adminId, String ip) {
        CommercialPayment p = leaguePayment(paymentId);
        if (p.getReceivedDate() == null) {
            throw new BusinessRuleException(Msg.t("error.tvDistribution.recordThePaymentAsReceived"));
        }
        if (distributionRepository.existsByPaymentId(paymentId)
                || paymentRepository.markDistributed(paymentId, LocalDateTime.now(clock)) == 0) {
            throw new BusinessRuleException(Msg.t("error.tvDistribution.thisPaymentHasAlreadyBeen"));
        }
        LocalDate today = LocalDate.now(clock);
        List<Share> shares = split(p.getAmount(), app.tv().equalSharePercent(), currentTable());
        for (Share s : shares) {
            Income income = new Income();
            income.setClub(clubRepository.getReferenceById(s.clubId()));
            income.setSource(IncomeSource.TV);
            income.setAmount(s.total());
            income.setDate(today);
            income.setReference("TV-P" + paymentId);
            income.setDescription("League TV rights share: payment #" + paymentId + ", position " + s.position()
                    + " (equal " + s.equalShare().toPlainString() + " + performance " + s.performanceShare().toPlainString() + ")");
            income.setRecordedBy(userRepository.getReferenceById(adminId));
            incomeRepository.save(income);

            TvDistribution d = new TvDistribution();
            d.setPayment(paymentRepository.getReferenceById(paymentId));
            d.setClub(clubRepository.getReferenceById(s.clubId()));
            d.setLeaguePosition(s.position());
            d.setEqualShare(s.equalShare());
            d.setPerformanceShare(s.performanceShare());
            d.setAmount(s.total());
            d.setIncome(income);
            d.setDistributedBy(userRepository.getReferenceById(adminId));
            distributionRepository.save(d);
        }
        distributionRepository.flush();
        auditService.log(adminId, AuditAction.CREATE, "tv_distributions", paymentId, null,
                AuditJson.of("paymentId", paymentId, "amount", p.getAmount(), "clubs", shares.size(),
                        "equalPercent", app.tv().equalSharePercent()), ip);
        cacheService.evictResults();
        return shares.size();
    }

    private List<ClubPosition> currentTable() {
        List<StandingRow> table = standingsService.table(settings.currentSeason());
        return table.stream().map(r -> new ClubPosition(r.clubId(), r.clubName(), r.position(), r.played())).toList();
    }

    private CommercialPayment leaguePayment(Integer paymentId) {
        CommercialPayment p = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.tvDistribution.paymentNotFound")));
        if (p.getContract().getClub() != null || p.getContract().getType() != SponsorshipType.TV) {
            throw new BusinessRuleException(Msg.t("error.tvDistribution.onlyLeagueTvPaymentsCan"));
        }
        return p;
    }
}
