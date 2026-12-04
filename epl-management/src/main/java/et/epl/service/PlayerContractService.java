package et.epl.service;

import et.epl.dto.PlayerContractForm;
import et.epl.entity.Contract;
import et.epl.entity.Player;
import et.epl.entity.enums.ContractStatus;
import et.epl.repository.ContractRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.WagePaymentRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

/**
 * Player contracts (wage contracts with the club): the director's list and detail of the OWN club, a new contract for a
 * registered player without a running one, and the player's own contract page. A contract never belongs to another
 * club's user: every read by id checks the club (403).
 */
@Service
public class PlayerContractService {

    public static final int ENDING_SOON_DAYS = 90;
    public static final int MAX_YEARS = 5;

    private final ContractRepository contractRepository;
    private final PlayerRepository playerRepository;
    private final WagePaymentRepository wageRepository;
    private final ContractService contractService;
    private final Clock clock;

    public PlayerContractService(ContractRepository contractRepository, PlayerRepository playerRepository,
                                 WagePaymentRepository wageRepository, ContractService contractService, Clock clock) {
        this.contractRepository = contractRepository;
        this.playerRepository = playerRepository;
        this.wageRepository = wageRepository;
        this.contractService = contractService;
        this.clock = clock;
    }

    /** One row of a contract list. running = ACTIVE and not ended; endingSoon = running and ends within 90 days. */
    public record Row(Contract contract, long daysLeft, boolean running, boolean endingSoon, int percentDone) {
        public Player player() {
            return contract.getPlayer();
        }
    }

    public record ClubContracts(List<Row> rows, long running, long endingSoon, BigDecimal monthlyWages, List<Player> withoutContract,
                                List<Player> waiting) {
    }

    Row row(Contract c, LocalDate today) {
        long daysLeft = Math.max(0, ChronoUnit.DAYS.between(today, c.getEndDate()));
        boolean running = c.getStatus() == ContractStatus.ACTIVE && !c.getEndDate().isBefore(today);
        long total = Math.max(1, ChronoUnit.DAYS.between(c.getStartDate(), c.getEndDate()));
        long done = Math.min(total, Math.max(0, ChronoUnit.DAYS.between(c.getStartDate(), today)));
        return new Row(c, daysLeft, running, running && daysLeft <= ENDING_SOON_DAYS, (int) (done * 100 / total));
    }

    /**
     * @param search      part of the player's name (null = all)
     * @param endingSoon  only running contracts ending within 90 days
     */
    @Transactional(readOnly = true)
    public ClubContracts forClub(Integer clubId, String search, boolean endingSoon) {
        LocalDate today = LocalDate.now(clock);
        List<Row> all = contractRepository.findForClub(clubId).stream().map(c -> row(c, today)).toList();
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        List<Row> rows = all.stream()
                .filter(r -> q.isEmpty() || (r.player().getFirstName() + " " + r.player().getLastName()).toLowerCase(Locale.ROOT).contains(q))
                .filter(r -> !endingSoon || r.endingSoon())
                .toList();
        BigDecimal wages = all.stream().filter(Row::running).map(r -> r.contract().getMonthlyWage()).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ClubContracts(rows, all.stream().filter(Row::running).count(), all.stream().filter(Row::endingSoon).count(), wages,
                playerRepository.findWithoutRunningContract(clubId, today),
                playerRepository.findByClubIdAndStatus(clubId, et.epl.entity.enums.PlayerStatus.PENDING));
    }

    public record Detail(Row row, List<et.epl.entity.WagePayment> wages) {
    }

    /** One contract of the director's club; another club's contract -> 403. */
    @Transactional(readOnly = true)
    public Detail detail(Integer contractId, Integer clubId) {
        Contract c = contractRepository.findFull(contractId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.contract.notFound")));
        if (!c.getClub().getId().equals(clubId)) {
            throw new AccessDeniedException("Contract " + contractId + " is not in club " + clubId);
        }
        return new Detail(row(c, LocalDate.now(clock)), wageRepository.findByContractIdOrderByMonthDesc(contractId));
    }

    /** A new ACTIVE contract for a registered player of the club without a running contract. */
    @Transactional
    public Contract create(Integer clubId, PlayerContractForm form, Integer userId, String ip) {
        Player p = playerRepository.findById(form.getPlayerId())
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.player.notFound")));
        if (p.getClub() == null || !p.getClub().getId().equals(clubId)) {
            throw new AccessDeniedException("Player " + p.getId() + " is not in club " + clubId);
        }
        if (!PlayerRegistrationService.SQUAD.contains(p.getStatus())) {
            throw new BusinessRuleException(Msg.t("error.contract.notRegistered"));
        }
        LocalDate today = LocalDate.now(clock);
        if (contractRepository.hasRunning(p.getId(), today)) {
            throw new BusinessRuleException(Msg.t("error.contract.alreadyRunning"));
        }
        if (!form.getEndDate().isAfter(form.getStartDate())) {
            throw new BusinessRuleException(Msg.t("error.contract.endAfterStart"));
        }
        if (form.getEndDate().isAfter(form.getStartDate().plusYears(MAX_YEARS))) {
            throw new BusinessRuleException(Msg.t("error.contract.tooLong", MAX_YEARS));
        }
        if (form.getEndDate().isBefore(today)) {
            throw new BusinessRuleException(Msg.t("error.contract.endInPast"));
        }
        String terms = form.getBonusTerms() == null || form.getBonusTerms().isBlank() ? null : form.getBonusTerms().trim();
        Contract c = contractService.create(p, p.getClub(), form.getStartDate(), form.getEndDate(), form.getMonthlyWage(),
                form.getReleaseClause(), terms, userId, ip);
        if (form.getSigningBonus() != null && form.getSigningBonus().signum() > 0) {
            c.setSigningBonus(form.getSigningBonus());
            contractRepository.save(c);
        }
        return c;
    }

    public record PlayerView(Player player, Row current, List<Row> history) {
    }

    /** player/contract: the logged-in player's contracts (current first). */
    @Transactional(readOnly = true)
    public PlayerView forPlayer(Integer playerId) {
        Player p = playerRepository.findById(playerId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.player.notFound")));
        if (p.getClub() != null) {
            p.getClub().getName();
        }
        LocalDate today = LocalDate.now(clock);
        List<Row> rows = contractRepository.findForPlayer(playerId).stream().map(c -> row(c, today)).toList();
        Row current = rows.stream().filter(Row::running).findFirst().orElse(null);
        return new PlayerView(p, current, rows.stream().filter(r -> r != current).toList());
    }
}
