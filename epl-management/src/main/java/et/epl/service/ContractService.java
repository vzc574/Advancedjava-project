package et.epl.service;

import et.epl.entity.Club;
import et.epl.entity.Contract;
import et.epl.entity.Player;
import et.epl.entity.PlayerClubHistory;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ContractStatus;
import et.epl.repository.ContractRepository;
import et.epl.repository.PlayerClubHistoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Player contracts and the career history (player_club_history). Used by the transfer approval;
 * every change is audited. Must run inside the caller's transaction (MANDATORY).
 */
@Service
public class ContractService {

    private final ContractRepository contractRepository;
    private final PlayerClubHistoryRepository historyRepository;
    private final AuditService auditService;

    public ContractService(ContractRepository contractRepository, PlayerClubHistoryRepository historyRepository,
                           AuditService auditService) {
        this.contractRepository = contractRepository;
        this.historyRepository = historyRepository;
        this.auditService = auditService;
    }

    /** Every ACTIVE contract of the player becomes TERMINATED. Returns how many. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int terminateActive(Integer playerId, String reason, Integer userId, String ip) {
        List<Contract> active = contractRepository.findByPlayerIdAndStatus(playerId, ContractStatus.ACTIVE);
        for (Contract c : active) {
            c.setStatus(ContractStatus.TERMINATED);
            contractRepository.save(c);
            auditService.log(userId, AuditAction.UPDATE, "contracts", c.getId(), AuditJson.of("status", "ACTIVE"),
                    AuditJson.of("status", "TERMINATED", "reason", reason), ip);
        }
        return active.size();
    }

    /** A new ACTIVE contract (from the agreed transfer terms). */
    @Transactional(propagation = Propagation.MANDATORY)
    public Contract create(Player player, Club club, LocalDate start, LocalDate end, BigDecimal monthlyWage,
                           BigDecimal releaseClause, String terms, Integer userId, String ip) {
        Contract c = new Contract();
        c.setPlayer(player);
        c.setClub(club);
        c.setStartDate(start);
        c.setEndDate(end);
        c.setMonthlyWage(monthlyWage);
        c.setSigningBonus(BigDecimal.ZERO);
        c.setReleaseClause(releaseClause);
        c.setBonusTerms(terms);
        c.setStatus(ContractStatus.ACTIVE);
        contractRepository.saveAndFlush(c);
        auditService.log(userId, AuditAction.CREATE, "contracts", c.getId(), null,
                AuditJson.of("playerId", player.getId(), "clubId", club.getId(), "startDate", start, "endDate", end,
                        "monthlyWage", monthlyWage, "releaseClause", releaseClause, "status", "ACTIVE"), ip);
        return c;
    }

    /** Career history: close the open spell (to_date = day before / on the move) and open one at the new club. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void moveHistory(Player player, Club newClub, LocalDate day, Integer userId, String ip) {
        historyRepository.findFirstByPlayerIdAndToDateIsNull(player.getId()).ifPresent(open -> {
            LocalDate to = day.isBefore(open.getFromDate()) ? open.getFromDate() : day;
            open.setToDate(to);
            historyRepository.save(open);
            auditService.log(userId, AuditAction.UPDATE, "player_club_history", open.getId(), AuditJson.of("toDate", null),
                    AuditJson.of("toDate", to), ip);
        });
        PlayerClubHistory h = new PlayerClubHistory();
        h.setPlayer(player);
        h.setClub(newClub);
        h.setFromDate(day);
        historyRepository.saveAndFlush(h);
        auditService.log(userId, AuditAction.CREATE, "player_club_history", h.getId(), null,
                AuditJson.of("playerId", player.getId(), "clubId", newClub.getId(), "fromDate", day), ip);
    }
}
