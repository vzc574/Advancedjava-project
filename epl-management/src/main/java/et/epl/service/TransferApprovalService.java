package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.dto.IncomeForm;
import et.epl.entity.Club;
import et.epl.entity.Player;
import et.epl.entity.Transfer;
import et.epl.entity.User;
import et.epl.entity.enums.AgentStatus;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.IncomeSource;
import et.epl.entity.enums.ListingStatus;
import et.epl.entity.enums.PlayerStatus;
import et.epl.entity.enums.Role;
import et.epl.entity.enums.TransferStatus;
import et.epl.repository.ClubRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.TransferListingRepository;
import et.epl.repository.TransferQueries;
import et.epl.repository.TransferRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * League approval of transfers (ADMIN). Approving does EVERYTHING in one transaction:
 * old contract TERMINATED, player moved, new contract, career history, income for the seller,
 * expenses (fee + agent fee) for the buyer, transfer APPROVED, public caches cleared.
 * If any step fails, nothing is saved.
 */
@Service
public class TransferApprovalService {

    private final TransferRepository transferRepository;
    private final PlayerRepository playerRepository;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final TransferListingRepository listingRepository;
    private final et.epl.repository.BidRepository bidRepository;
    private final ContractService contractService;
    private final IncomeService incomeService;
    private final ExpenseService expenseService;
    private final TransferWindowService windowService;
    private final TransferQueries queries;
    private final AuditService auditService;
    private final PublicCacheService publicCache;
    private final AppProperties app;
    private final Clock clock;

    public TransferApprovalService(TransferRepository transferRepository, PlayerRepository playerRepository,
                                   ClubRepository clubRepository, UserRepository userRepository,
                                   TransferListingRepository listingRepository, et.epl.repository.BidRepository bidRepository,
                                   ContractService contractService, IncomeService incomeService,
                                   ExpenseService expenseService, TransferWindowService windowService,
                                   TransferQueries queries, AuditService auditService, PublicCacheService publicCache,
                                   AppProperties app, Clock clock) {
        this.transferRepository = transferRepository;
        this.playerRepository = playerRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.listingRepository = listingRepository;
        this.bidRepository = bidRepository;
        this.contractService = contractService;
        this.incomeService = incomeService;
        this.expenseService = expenseService;
        this.windowService = windowService;
        this.queries = queries;
        this.auditService = auditService;
        this.publicCache = publicCache;
        this.app = app;
        this.clock = clock;
    }

    /** Domain events (et.epl.event), delivered to listeners AFTER the commit. Unit tests keep the no-op default. */
    private org.springframework.context.ApplicationEventPublisher domainEvents = e -> { };

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDomainEvents(org.springframework.context.ApplicationEventPublisher domainEvents) {
        this.domainEvents = domainEvents;
    }

    // ===================================================================== list with warnings

    public record PendingTransfer(Transfer transfer, List<String> warnings, TransferQueries.Funds buyerFunds,
                                  List<ListingService.BidRow> bids) {
        public boolean auction() {
            return transfer.getListing() != null;
        }

        public BigDecimal total() {
            return transfer.getFee().add(transfer.getAgentCommission() == null ? BigDecimal.ZERO : transfer.getAgentCommission());
        }
    }

    @Transactional(readOnly = true)
    public List<PendingTransfer> pending() {
        boolean windowOpen = windowService.isOpen();
        return transferRepository.findFullByStatus(TransferStatus.PENDING).stream().map(t -> {
            TransferQueries.Funds funds = queries.funds(t.getToClub().getId(), null, t.getId());
            List<ListingService.BidRow> bids = t.getListing() == null ? List.of()
                    : bidRepository.findHistory(t.getListing().getId()).stream()
                    .map(b -> new ListingService.BidRow(b.getBiddingClub().getId(), b.getBiddingClub().getName(),
                            b.getAmount(), b.getBidTime())).toList();
            return new PendingTransfer(t, warnings(t, funds, windowOpen), funds, bids);
        }).toList();
    }

    /** The warnings the admin sees before deciding. */
    List<String> warnings(Transfer t, TransferQueries.Funds funds, boolean windowOpen) {
        List<String> w = new ArrayList<>();
        BigDecimal fee = t.getFee();
        BigDecimal commission = t.getAgentCommission() == null ? BigDecimal.ZERO : t.getAgentCommission();
        if (fee.signum() == 0) {
            w.add("Transfer fee is ETB 0" + (t.getFeeExplanation() == null ? "" : " - reason given: " + t.getFeeExplanation()));
        }
        if (t.getAgent() != null && t.getAgent().getStatus() != AgentStatus.REGISTERED) {
            w.add("Agent " + t.getAgent().getFullName() + " is " + t.getAgent().getStatus());
        }
        if (commission.signum() > 0 && t.getAgent() == null) {
            w.add("A commission without a registered agent");
        }
        if (TransferRules.commissionAbove(fee, commission, app.market().warnCommissionPercent())) {
            w.add("Agent commission is above " + app.market().warnCommissionPercent() + "% of the fee");
        }
        if (funds != null && funds.available().compareTo(fee.add(commission)) < 0) {
            w.add("Buyer's available money (" + Money.format(funds.available()) + ") is below fee + commission ("
                    + Money.format(fee.add(commission)) + ")");
        }
        if (!windowOpen) {
            w.add("The transfer window is closed - approval is not possible now");
        }
        long others = transferRepository.countByPlayerIdAndStatusInAndIdNot(t.getPlayer().getId(), TransferService.IN_PROGRESS, t.getId());
        if (others > 0) {
            w.add("The player has " + others + " other transfer(s) in progress");
        }
        if (t.getFromClub() != null && (t.getPlayer().getClub() == null
                || !t.getPlayer().getClub().getId().equals(t.getFromClub().getId()))) {
            w.add("The player is no longer at " + t.getFromClub().getName());
        }
        return w;
    }

    // ===================================================================== approve

    /** Stage 17A: training compensation (optional so the plain unit tests can build this service without it). */
    private et.epl.service.academy.TrainingCompensationService compensation;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCompensation(et.epl.service.academy.TrainingCompensationService compensation) {
        this.compensation = compensation;
    }

    /** Stage 17A: what the training clubs would get for this transfer (approval page). */
    @Transactional(readOnly = true)
    public et.epl.service.academy.TrainingCompensationService.Plan compensationPlan(Integer transferId) {
        Transfer t = transferRepository.findFull(transferId).orElseThrow();
        return compensation == null ? null : compensation.plan(t);
    }

    public record ApprovalResult(Integer transferId, Integer newContractId, Integer incomeId, Integer feeExpenseId,
                                 Integer agentExpenseId, int otherTransfersCancelled) {
    }

    @Transactional
    public ApprovalResult approve(Integer transferId, UserPrincipal admin, String ip) {
        requireAdmin(admin);
        Transfer t = transferRepository.findFull(transferId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.transferApproval.transferNotFound")));
        TransferRules.checkMove(t.getStatus(), TransferStatus.APPROVED);
        windowService.requireOpen("Approving a transfer");
        if (!t.hasTerms()) {
            throw new BusinessRuleException(Msg.t("error.transferApproval.theTransferHasNoContract"));
        }
        Player player = t.getPlayer();
        Club from = t.getFromClub();
        Club to = t.getToClub();
        if (from != null && (player.getClub() == null || !player.getClub().getId().equals(from.getId()))) {
            throw new BusinessRuleException(Msg.t("error.transferApproval.noLongerPlaysForReject", TransferService.name(player), from.getName()));
        }
        Integer requesterId = requesterOf(t, admin.getId());
        LocalDate today = LocalDate.now(clock);
        BigDecimal fee = t.getFee();
        BigDecimal commission = t.getAgentCommission() == null ? BigDecimal.ZERO : t.getAgentCommission();
        String who = TransferService.name(player);

        // claim the transfer first: a second admin clicking at the same moment gets 0 rows and an error
        if (transferRepository.changeStatus(transferId, TransferStatus.PENDING, TransferStatus.APPROVED) == 0) {
            throw new BusinessRuleException(Msg.t("error.transferApproval.thisTransferWasDecidedBy"));
        }

        // 1. old contract TERMINATED; player -> buying club, ACTIVE
        int terminated = contractService.terminateActive(player.getId(), "Transfer #" + transferId + " to " + to.getName(),
                admin.getId(), ip);
        Player p = playerRepository.findById(player.getId()).orElseThrow();
        Integer oldClubId = p.getClub() == null ? null : p.getClub().getId();
        PlayerStatus oldStatus = p.getStatus();
        p.setClub(clubRepository.getReferenceById(to.getId()));
        p.setStatus(PlayerStatus.ACTIVE);
        playerRepository.save(p);
        auditService.log(admin.getId(), AuditAction.UPDATE, "players", p.getId(),
                AuditJson.of("clubId", oldClubId, "status", oldStatus),
                AuditJson.of("clubId", to.getId(), "status", "ACTIVE", "transferId", transferId), ip);

        // 2. the new contract from the agreed terms
        Club toClub = clubRepository.getReferenceById(to.getId());
        var contract = contractService.create(p, toClub, t.getProposedStartDate(), t.getProposedEndDate(),
                t.getProposedMonthlyWage(), t.getProposedReleaseClause(), "Transfer #" + transferId, admin.getId(), ip);

        // 3. career history
        contractService.moveHistory(p, toClub, today, admin.getId(), ip);

        // 4. income for the selling club
        Integer incomeId = null;
        if (fee.signum() > 0 && from != null) {
            IncomeForm income = new IncomeForm();
            income.setSource(IncomeSource.TRANSFER);
            income.setAmount(fee);
            income.setDate(today);
            income.setReference("TRF-" + transferId);
            income.setDescription("Transfer fee: " + who + " to " + to.getName());
            incomeId = incomeService.record(from.getId(), admin.getId(), income, ip).getId();
        }

        // 5. expenses for the buying club (APPROVED; paid with the normal "mark as paid" flow)
        Integer feeExpenseId = null;
        Integer agentExpenseId = null;
        if (fee.signum() > 0) {
            feeExpenseId = expenseService.createApprovedTransferExpense(to.getId(), transferId, ExpenseCategory.TRANSFER,
                    "Transfer fee: " + who + (from == null ? "" : " from " + from.getName()) + " (transfer #" + transferId + ")",
                    fee, requesterId, admin.getId(), ip).getId();
        }
        if (commission.signum() > 0) {
            agentExpenseId = expenseService.createApprovedTransferExpense(to.getId(), transferId, ExpenseCategory.AGENT_FEE,
                    "Agent commission: " + (t.getAgent() == null ? "-" : t.getAgent().getFullName()) + " for " + who
                            + " (transfer #" + transferId + ")", commission, requesterId, admin.getId(), ip).getId();
        }

        // 5b. Stage 17A: training compensation for the clubs that trained him (same transaction)
        Object compensationInfo = null;
        if (compensation != null && fee.signum() > 0) {
            var applied = compensation.apply(p, transferId, to.getId(), fee, requesterId, admin.getId(), ip);
            if (applied.plan().applies()) {
                compensationInfo = AuditJson.of("total", applied.plan().total(), "incomes", applied.incomeIds(),
                        "expenseId", applied.expenseId());
            }
        }

        // 6. the transfer itself
        Transfer fresh = transferRepository.findById(transferId).orElseThrow();
        fresh.setApprovedBy(userRepository.getReferenceById(admin.getId()));
        fresh.setTransferDate(today);
        transferRepository.save(fresh);
        auditService.log(admin.getId(), AuditAction.APPROVE, "transfers", transferId, AuditJson.of("status", "PENDING"),
                AuditJson.of("status", "APPROVED", "playerId", p.getId(), "fromClubId", from == null ? null : from.getId(),
                        "toClubId", to.getId(), "fee", fee, "commission", commission, "contractsTerminated", terminated,
                        "newContractId", contract.getId(), "incomeId", incomeId, "feeExpenseId", feeExpenseId,
                        "agentExpenseId", agentExpenseId, "trainingCompensation", compensationInfo), ip);

        // other offers for the same player are now pointless
        int cancelled = 0;
        for (Transfer other : transferRepository.findForPlayer(p.getId())) {
            if (!other.getId().equals(transferId) && other.getStatus().isOpen()
                    && transferRepository.changeStatus(other.getId(), other.getStatus(), TransferStatus.CANCELLED) == 1) {
                cancelled++;
                auditService.log(admin.getId(), AuditAction.UPDATE, "transfers", other.getId(),
                        AuditJson.of("status", other.getStatus()),
                        AuditJson.of("status", "CANCELLED", "reason", "Player moved by transfer #" + transferId), ip);
            }
        }
        // an open auction of the player at his old club ends too (bids stay as they are: insert only)
        listingRepository.findByPlayerIdAndStatus(p.getId(), ListingStatus.OPEN)
                .forEach(l -> {
                    l.setStatus(ListingStatus.CANCELLED);
                    l.setCancelledReason("Player moved by transfer #" + transferId);
                    listingRepository.save(l);
                    auditService.log(admin.getId(), AuditAction.UPDATE, "transfer_listings", l.getId(),
                            AuditJson.of("status", "OPEN"), AuditJson.of("status", "CANCELLED", "transferId", transferId), ip);
                });

        publicCache.evictAll();
        domainEvents.publishEvent(new et.epl.event.TransferStatusChangedEvent(transferId, p.getId(),
                from == null ? null : from.getId(), to.getId(), "PENDING", "APPROVED", admin.getId()));
        return new ApprovalResult(transferId, contract.getId(), incomeId, feeExpenseId, agentExpenseId, cancelled);
    }

    // ===================================================================== reject

    @Transactional
    public void reject(Integer transferId, UserPrincipal admin, String reason, String ip) {
        requireAdmin(admin);
        String clean = reason == null ? "" : reason.trim();
        if (clean.length() < 5) {
            throw new BusinessRuleException(Msg.t("error.transferApproval.writeAReasonAtLeast"));
        }
        Transfer t = transferRepository.findById(transferId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.transferApproval.transferNotFound")));
        TransferRules.checkMove(t.getStatus(), TransferStatus.REJECTED);
        if (t.getStatus() != TransferStatus.PENDING) {
            throw new BusinessRuleException(Msg.t("error.transferApproval.onlyTransfersWaitingForThe"));
        }
        if (transferRepository.changeStatus(transferId, TransferStatus.PENDING, TransferStatus.REJECTED) == 0) {
            throw new BusinessRuleException(Msg.t("error.transferApproval.thisTransferWasDecidedBy"));
        }
        Transfer fresh = transferRepository.findById(transferId).orElseThrow();
        fresh.setRejectionReason("League: " + (clean.length() > 240 ? clean.substring(0, 240) : clean));
        fresh.setApprovedBy(userRepository.getReferenceById(admin.getId()));
        transferRepository.save(fresh);
        auditService.log(admin.getId(), AuditAction.REJECT, "transfers", transferId, AuditJson.of("status", "PENDING"),
                AuditJson.of("status", "REJECTED", "reason", clean), ip);
        domainEvents.publishEvent(new et.epl.event.TransferStatusChangedEvent(transferId, t.getPlayer().getId(),
                t.getFromClub() == null ? null : t.getFromClub().getId(), t.getToClub().getId(), "PENDING", "REJECTED", admin.getId()));
    }

    // ===================================================================== helpers

    /**
     * requested_by of the buyer's expenses: the user who made the offer / winning bid. Old rows without one:
     * the first active director of the buying club.
     */
    private Integer requesterOf(Transfer t, Integer adminId) {
        if (t.getRequestedBy() != null && !t.getRequestedBy().getId().equals(adminId)) {
            return t.getRequestedBy().getId();
        }
        return userRepository.findByClubIdAndRoleInAndActiveTrueOrderByFullNameAsc(t.getToClub().getId(),
                        EnumSet.of(Role.DIRECTOR)).stream().map(User::getId).findFirst()
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.transferApproval.theBuyingClubHasNo")));
    }

    private static void requireAdmin(UserPrincipal u) {
        if (u.getRole() != Role.ADMIN) {
            throw new AccessDeniedException("Only the league admin decides on transfers");
        }
    }
}
