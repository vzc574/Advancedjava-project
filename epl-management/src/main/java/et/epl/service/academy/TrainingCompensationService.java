package et.epl.service.academy;

import et.epl.dto.IncomeForm;
import et.epl.entity.AcademyHistory;
import et.epl.entity.Player;
import et.epl.entity.Transfer;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.IncomeSource;
import et.epl.repository.AcademyHistoryRepository;
import et.epl.service.ExpenseService;
import et.epl.service.IncomeService;
import et.epl.service.SettingsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stage 17A: training compensation - protects the clubs that developed a player.
 * <p>
 * When a transfer of a player under {@code academy_comp_max_age} (23) is APPROVED and the player trained at academies of
 * OTHER clubs than the buying club (academy_history, matched by the hash of name + date of birth), {@code academy_comp_percent}
 * (5 %) of the fee is shared between those training clubs in proportion to the days trained there. Each training club gets
 * an income (source TRANSFER, reference TCOMP-&lt;transfer&gt;), the buying club one APPROVED expense (category TRANSFER)
 * for the total. {@link #apply} runs INSIDE the approval transaction (Propagation.MANDATORY): if anything fails, the whole
 * approval is rolled back.
 */
@Service
public class TrainingCompensationService {

    private final AcademyHistoryRepository historyRepository;
    private final IncomeService incomeService;
    private final ExpenseService expenseService;
    private final SettingsService settings;
    private final Clock clock;

    public TrainingCompensationService(AcademyHistoryRepository historyRepository, IncomeService incomeService,
                                       ExpenseService expenseService, SettingsService settings, Clock clock) {
        this.historyRepository = historyRepository;
        this.incomeService = incomeService;
        this.expenseService = expenseService;
        this.settings = settings;
        this.clock = clock;
    }

    public record Share(Integer clubId, String clubName, long days, BigDecimal amount) {
    }

    /** total = sum of the shares; empty shares = no compensation (with the reason). */
    public record Plan(BigDecimal total, int percent, List<Share> shares, String reason) {

        public boolean applies() {
            return !shares.isEmpty();
        }
    }

    /** What would be paid for this transfer (shown on the approval page; also used by {@link #apply}). */
    @Transactional(readOnly = true)
    public Plan plan(Transfer t) {
        return plan(t.getPlayer(), t.getToClub().getId(), t.getFee());
    }

    Plan plan(Player player, Integer buyingClubId, BigDecimal fee) {
        LocalDate today = LocalDate.now(clock);
        int percent = settings.academyCompPercent();
        int maxAge = settings.academyCompMaxAge();
        if (fee == null || fee.signum() <= 0 || percent <= 0) {
            return new Plan(BigDecimal.ZERO, percent, List.of(), "No fee");
        }
        int age = Period.between(player.getDateOfBirth(), today).getYears();
        if (age >= maxAge) {
            return new Plan(BigDecimal.ZERO, percent, List.of(), "Player is " + age + " (compensation only under " + maxAge + ")");
        }
        String key = AcademyService.personKey(player.getFirstName(), player.getLastName(), player.getDateOfBirth());
        Map<Integer, Long> days = new LinkedHashMap<>();
        Map<Integer, String> names = new LinkedHashMap<>();
        for (AcademyHistory h : historyRepository.findByPerson(key)) {
            Integer club = h.getClub().getId();
            if (club.equals(buyingClubId)) {
                continue;
            }
            LocalDate end = h.getToDate() == null || h.getToDate().isAfter(today) ? today : h.getToDate();
            long d = Math.max(1, ChronoUnit.DAYS.between(h.getFromDate(), end));
            days.merge(club, d, Long::sum);
            names.put(club, h.getClub().getName());
        }
        if (days.isEmpty()) {
            return new Plan(BigDecimal.ZERO, percent, List.of(), "No academy history at other clubs");
        }
        return new Plan(totalOf(fee, percent), percent, split(totalOf(fee, percent), days, names), null);
    }

    static BigDecimal totalOf(BigDecimal fee, int percent) {
        return fee.multiply(BigDecimal.valueOf(percent)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    /**
     * Shares in proportion to the days, rounded down to the cent; the cents left over go to the club with the most days,
     * so the shares always add up exactly to the total.
     */
    public static List<Share> split(BigDecimal total, Map<Integer, Long> days, Map<Integer, String> names) {
        long all = days.values().stream().mapToLong(Long::longValue).sum();
        List<Share> shares = new ArrayList<>();
        BigDecimal given = BigDecimal.ZERO;
        Integer biggest = null;
        for (var e : days.entrySet()) {
            BigDecimal amount = total.multiply(BigDecimal.valueOf(e.getValue()))
                    .divide(BigDecimal.valueOf(all), 2, RoundingMode.DOWN);
            shares.add(new Share(e.getKey(), names.get(e.getKey()), e.getValue(), amount));
            given = given.add(amount);
            if (biggest == null || e.getValue() > days.get(biggest)) {
                biggest = e.getKey();
            }
        }
        BigDecimal rest = total.subtract(given);
        if (rest.signum() != 0) {
            for (int i = 0; i < shares.size(); i++) {
                Share s = shares.get(i);
                if (s.clubId().equals(biggest)) {
                    shares.set(i, new Share(s.clubId(), s.clubName(), s.days(), s.amount().add(rest)));
                }
            }
        }
        return shares;
    }

    public record Applied(Plan plan, List<Integer> incomeIds, Integer expenseId) {
    }

    /** Books the compensation. MUST run inside the transfer approval transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Applied apply(Player player, Integer transferId, Integer buyingClubId, BigDecimal fee, Integer requesterId,
                         Integer adminId, String ip) {
        Plan plan = plan(player, buyingClubId, fee);
        if (!plan.applies()) {
            return new Applied(plan, List.of(), null);
        }
        LocalDate today = LocalDate.now(clock);
        String who = player.getFirstName() + " " + player.getLastName();
        List<Integer> incomes = new ArrayList<>();
        for (Share s : plan.shares()) {
            if (s.amount().signum() <= 0) {
                continue;
            }
            IncomeForm income = new IncomeForm();
            income.setSource(IncomeSource.TRANSFER);
            income.setAmount(s.amount());
            income.setDate(today);
            income.setReference("TCOMP-" + transferId);
            income.setDescription("Training compensation: " + who + " (" + s.days() + " days at the academy, transfer #" + transferId + ")");
            incomes.add(incomeService.record(s.clubId(), adminId, income, ip).getId());
        }
        Integer expenseId = expenseService.createApprovedTransferExpense(buyingClubId, transferId, ExpenseCategory.TRANSFER,
                "Training compensation " + plan.percent() + "%: " + who + " (transfer #" + transferId + ")",
                plan.total(), requesterId, adminId, ip).getId();
        return new Applied(plan, incomes, expenseId);
    }
}
