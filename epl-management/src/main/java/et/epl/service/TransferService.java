package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.dto.DirectTransferForm;
import et.epl.dto.PlayerDecisionForm;
import et.epl.dto.TransferTermsForm;
import et.epl.entity.Agent;
import et.epl.entity.Contract;
import et.epl.entity.Player;
import et.epl.entity.Transfer;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ContractStatus;
import et.epl.entity.enums.ListingStatus;
import et.epl.entity.enums.PlayerDecision;
import et.epl.entity.enums.PlayerStatus;
import et.epl.entity.enums.Role;
import et.epl.entity.enums.SellerDecision;
import et.epl.entity.enums.TransferStatus;
import et.epl.repository.ClubRepository;
import et.epl.repository.ContractRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.TransferListingRepository;
import et.epl.repository.TransferRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;

/**
 * The transfer itself, before the league decides:
 * personal terms (buying club), direct offers, the selling club's answer and the player's answer.
 * Status changes only along TransferRules; each one is a conditional UPDATE (WHERE status = expected),
 * so two people acting at the same moment cannot both change the transfer.
 */
@Service
public class TransferService {

    static final EnumSet<TransferStatus> IN_PROGRESS =
            EnumSet.of(TransferStatus.AWAITING_SELLER, TransferStatus.AWAITING_PLAYER, TransferStatus.PENDING);

    private final TransferRepository transferRepository;
    private final PlayerRepository playerRepository;
    private final ContractRepository contractRepository;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final TransferListingRepository listingRepository;
    private final AgentService agentService;
    private final AuditService auditService;
    private final AppProperties app;
    private final Clock clock;

    public TransferService(TransferRepository transferRepository, PlayerRepository playerRepository,
                           ContractRepository contractRepository, ClubRepository clubRepository,
                           UserRepository userRepository, TransferListingRepository listingRepository,
                           AgentService agentService, AuditService auditService, AppProperties app, Clock clock) {
        this.transferRepository = transferRepository;
        this.playerRepository = playerRepository;
        this.contractRepository = contractRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.listingRepository = listingRepository;
        this.agentService = agentService;
        this.auditService = auditService;
        this.app = app;
        this.clock = clock;
    }

    /** Domain events (et.epl.event), delivered to listeners AFTER the commit. Unit tests keep the no-op default. */
    private org.springframework.context.ApplicationEventPublisher domainEvents = e -> { };

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDomainEvents(org.springframework.context.ApplicationEventPublisher domainEvents) {
        this.domainEvents = domainEvents;
    }

    // ===================================================================== terms

    /** The buying club enters (or changes) the contract offer while the player has not answered. */
    @Transactional
    public void setTerms(UserPrincipal director, Integer transferId, TransferTermsForm form, String ip) {
        requireDirector(director);
        Transfer t = load(transferId);
        if (!t.getToClub().getId().equals(director.getClubId())) {
            throw new AccessDeniedException("Transfer of another club");
        }
        if (t.getStatus() != TransferStatus.AWAITING_PLAYER && t.getStatus() != TransferStatus.AWAITING_SELLER) {
            throw new BusinessRuleException(Msg.t("error.transfer.theTermsCanOnlyBe", t.getStatus()));
        }
        Agent agent = applyTerms(t, form, t.getFee());
        transferRepository.save(t);
        auditService.log(director.getId(), AuditAction.UPDATE, "transfers", t.getId(), null,
                AuditJson.of("monthlyWage", t.getProposedMonthlyWage(), "startDate", t.getProposedStartDate(),
                        "endDate", t.getProposedEndDate(), "releaseClause", t.getProposedReleaseClause(),
                        "agentId", agent == null ? null : agent.getId(), "commission", t.getAgentCommission()), ip);
    }

    /** Checks the terms and copies them into the transfer. Returns the agent (or null). */
    Agent applyTerms(Transfer t, TransferTermsForm form, BigDecimal fee) {
        LocalDate today = LocalDate.now(clock);
        TransferRules.checkContractDates(form.getStartDate(), form.getEndDate(), today);
        if (form.getMonthlyWage() == null || form.getMonthlyWage().signum() <= 0) {
            throw new BusinessRuleException(Msg.t("error.transfer.theMonthlyWageMustBe"));
        }
        BigDecimal commission = form.getAgentCommission() == null ? BigDecimal.ZERO : form.getAgentCommission();
        Agent agent = null;
        if (form.getAgentId() != null) {
            agent = agentService.requireRegistered(form.getAgentId());
        } else if (commission.signum() > 0) {
            throw new BusinessRuleException(Msg.t("error.transfer.aCommissionNeedsAnAgent"));
        }
        int max = app.market().maxCommissionPercent();
        if (!TransferRules.commissionAllowed(fee, commission, max)) {
            throw new BusinessRuleException(Msg.t("error.transfer.theAgentSCommissionCan", max, Money.format(fee.multiply(BigDecimal.valueOf(max)).divide(BigDecimal.valueOf(100)))));
        }
        t.setProposedMonthlyWage(form.getMonthlyWage());
        t.setProposedStartDate(form.getStartDate());
        t.setProposedEndDate(form.getEndDate());
        t.setProposedReleaseClause(form.getReleaseClause());
        t.setAgent(agent);
        t.setAgentCommission(commission);
        return agent;
    }

    // ===================================================================== direct offer

    /** A club makes an offer without an auction. Under contract -> AWAITING_SELLER; free agent -> AWAITING_PLAYER. */
    @Transactional
    public Transfer directOffer(UserPrincipal director, DirectTransferForm form, String ip) {
        requireDirector(director);
        Integer clubId = director.getClubId();
        Player p = playerRepository.findById(form.getPlayerId()).orElseThrow(() -> new BusinessRuleException(Msg.t("error.transfer.playerNotFound")));
        if (p.getClub() != null && p.getClub().getId().equals(clubId)) {
            throw new BusinessRuleException(Msg.t("error.transfer.alreadyPlaysForYourClub", name(p)));
        }
        if (p.getStatus() != PlayerStatus.ACTIVE && p.getStatus() != PlayerStatus.INJURED) {
            throw new BusinessRuleException(Msg.t("error.transfer.isAndCannotBeTransferred", name(p), p.getStatus()));
        }
        if (listingRepository.existsByPlayerIdAndStatus(p.getId(), ListingStatus.OPEN)) {
            throw new BusinessRuleException(Msg.t("error.transfer.isOnTheTransferMarket", name(p)));
        }
        if (transferRepository.findForPlayer(p.getId()).stream()
                .anyMatch(x -> x.getToClub().getId().equals(clubId) && x.getStatus().isOpen())) {
            throw new BusinessRuleException(Msg.t("error.transfer.yourClubAlreadyHasAn", name(p)));
        }
        LocalDate today = LocalDate.now(clock);
        Contract running = p.getClub() == null ? null
                : contractRepository.findRunning(p.getId(), ContractStatus.ACTIVE, today).orElse(null);
        boolean underContract = running != null;
        BigDecimal fee = form.getFee();
        String explanation = form.getFeeExplanation() == null || form.getFeeExplanation().isBlank() ? null
                : form.getFeeExplanation().trim();
        if (underContract && fee.signum() == 0 && explanation == null) {
            throw new BusinessRuleException(Msg.t("error.transfer.isUnderContractAFee", name(p)));
        }

        Transfer t = new Transfer();
        t.setPlayer(p);
        t.setFromClub(p.getClub());
        t.setToClub(clubRepository.getReferenceById(clubId));
        t.setFee(fee);
        t.setFeeExplanation(explanation);
        t.setTransferDate(today);
        t.setRequestedBy(userRepository.getReferenceById(director.getId()));
        t.setPlayerDecision(PlayerDecision.PENDING);
        if (underContract) {
            t.setStatus(TransferStatus.AWAITING_SELLER);
            t.setSellerDecision(SellerDecision.PENDING);
        } else {
            t.setStatus(TransferStatus.AWAITING_PLAYER);
            t.setSellerDecision(SellerDecision.NOT_NEEDED);
        }
        Agent agent = applyTerms(t, form, fee);
        transferRepository.saveAndFlush(t);
        auditService.log(director.getId(), AuditAction.CREATE, "transfers", t.getId(), null,
                AuditJson.of("type", "DIRECT", "playerId", p.getId(), "fromClubId", p.getClub() == null ? null : p.getClub().getId(),
                        "toClubId", clubId, "fee", fee, "feeExplanation", explanation, "status", t.getStatus(),
                        "monthlyWage", t.getProposedMonthlyWage(), "agentId", agent == null ? null : agent.getId(),
                        "commission", t.getAgentCommission()), ip);
        return t;
    }

    /** The buying club withdraws a direct offer before the league decides. */
    @Transactional
    public void cancel(UserPrincipal director, Integer transferId, String ip) {
        requireDirector(director);
        Transfer t = load(transferId);
        if (!t.getToClub().getId().equals(director.getClubId())) {
            throw new AccessDeniedException("Transfer of another club");
        }
        if (t.getListing() != null) {
            throw new BusinessRuleException(Msg.t("error.transfer.aWonAuctionCannotBe"));
        }
        if (t.getStatus() == TransferStatus.PENDING) {
            throw new BusinessRuleException(Msg.t("error.transfer.thePlayerHasAcceptedThe"));
        }
        move(t, TransferStatus.CANCELLED, director.getId());
        auditService.log(director.getId(), AuditAction.UPDATE, "transfers", transferId, AuditJson.of("status", t.getStatus()),
                AuditJson.of("status", "CANCELLED"), ip);
    }

    // ===================================================================== seller

    /** The director of the club that has the player under contract accepts or rejects a direct offer. */
    @Transactional
    public void sellerDecision(UserPrincipal director, Integer transferId, boolean accept, String reason, String ip) {
        requireDirector(director);
        Transfer t = load(transferId);
        if (t.getFromClub() == null || !t.getFromClub().getId().equals(director.getClubId())) {
            throw new AccessDeniedException("Offer for a player of another club");
        }
        if (t.getStatus() != TransferStatus.AWAITING_SELLER) {
            throw new BusinessRuleException(Msg.t("error.transfer.thisOfferIsNotWaiting", t.getStatus()));
        }
        String clean = reason == null ? null : reason.trim();
        if (!accept && (clean == null || clean.length() < 5)) {
            throw new BusinessRuleException(Msg.t("error.transfer.writeAReasonAtLeast"));
        }
        TransferStatus to = accept ? TransferStatus.AWAITING_PLAYER : TransferStatus.REJECTED;
        Transfer fresh = move(t, to, director.getId());
        fresh.setSellerDecision(accept ? SellerDecision.ACCEPTED : SellerDecision.REJECTED);
        if (!accept) {
            fresh.setRejectionReason("Selling club: " + clean);
        }
        transferRepository.save(fresh);
        auditService.log(director.getId(), accept ? AuditAction.APPROVE : AuditAction.REJECT, "transfers", transferId,
                AuditJson.of("status", "AWAITING_SELLER"), AuditJson.of("status", to, "sellerDecision",
                        fresh.getSellerDecision(), "reason", clean), ip);
    }

    // ===================================================================== player

    /** The player answers the offer (player/transfer-offers). */
    @Transactional
    public void playerDecision(UserPrincipal player, Integer transferId, PlayerDecisionForm form, String ip) {
        if (player.getRole() != Role.PLAYER || player.getPlayerId() == null) {
            throw new AccessDeniedException("Only the player answers his offers");
        }
        Transfer t = load(transferId);
        if (!t.getPlayer().getId().equals(player.getPlayerId())) {
            throw new AccessDeniedException("Offer for another player");
        }
        decide(t, Boolean.TRUE.equals(form.getAccept()), form.getReason(), null, player.getId(), ip);
    }

    /** The admin records the decision of a player who has no account; a note is required. */
    @Transactional
    public void playerDecisionByAdmin(UserPrincipal admin, Integer transferId, PlayerDecisionForm form, String ip) {
        if (admin.getRole() != Role.ADMIN) {
            throw new AccessDeniedException("Only the league admin records a decision for a player");
        }
        Transfer t = load(transferId);
        if (userRepository.findByPlayerId(t.getPlayer().getId()).isPresent()) {
            throw new BusinessRuleException(Msg.t("error.transfer.hasAnAccountAndMust", name(t.getPlayer())));
        }
        String note = form.getNote() == null ? "" : form.getNote().trim();
        if (note.length() < 5) {
            throw new BusinessRuleException(Msg.t("error.transfer.writeANoteAtLeast"));
        }
        decide(t, Boolean.TRUE.equals(form.getAccept()), form.getReason(), note, admin.getId(), ip);
    }

    private void decide(Transfer t, boolean accept, String reason, String note, Integer userId, String ip) {
        if (t.getStatus() != TransferStatus.AWAITING_PLAYER) {
            throw new BusinessRuleException(Msg.t("error.transfer.thisOfferIsNotWaiting2", t.getStatus()));
        }
        if (!t.hasTerms()) {
            throw new BusinessRuleException(Msg.t("error.transfer.theBuyingClubHasNot"));
        }
        String clean = reason == null ? null : reason.trim();
        if (!accept && (clean == null || clean.length() < 5)) {
            throw new BusinessRuleException(Msg.t("error.transfer.writeAReasonAtLeast"));
        }
        TransferStatus to = accept ? TransferStatus.PENDING : TransferStatus.REJECTED;
        Transfer fresh = move(t, to, userId);
        fresh.setPlayerDecision(accept ? PlayerDecision.ACCEPTED : PlayerDecision.REJECTED);
        fresh.setPlayerDecisionNote(note);
        if (!accept) {
            fresh.setRejectionReason("Player: " + clean);
        }
        transferRepository.save(fresh);
        auditService.log(userId, accept ? AuditAction.APPROVE : AuditAction.REJECT, "transfers", t.getId(),
                AuditJson.of("status", "AWAITING_PLAYER"), AuditJson.of("status", to, "playerDecision",
                        fresh.getPlayerDecision(), "reason", clean, "recordedForPlayerBy", note == null ? null : userId,
                        "note", note), ip);
    }

    // ===================================================================== views

    /** The club's transfers in progress (as buyer or seller). */
    @Transactional(readOnly = true)
    public List<Transfer> inProgressForClub(Integer clubId) {
        return transferRepository.findForClub(clubId, IN_PROGRESS);
    }

    /** All the club's transfers (any status), newest first. */
    @Transactional(readOnly = true)
    public List<Transfer> allForClub(Integer clubId) {
        return transferRepository.findForClub(clubId, EnumSet.allOf(TransferStatus.class));
    }

    @Transactional(readOnly = true)
    public List<Transfer> offersForPlayer(Integer playerId) {
        return transferRepository.findForPlayer(playerId);
    }

    /** Players that a director may make a direct offer for. */
    @Transactional(readOnly = true)
    public List<TargetOption> targets(Integer clubId) {
        LocalDate today = LocalDate.now(clock);
        List<Player> players = playerRepository.findTransferTargets(clubId);
        // latest running contract per player, loaded in ONE query (was one query per player)
        java.util.Map<Integer, Contract> running = new java.util.HashMap<>();
        if (!players.isEmpty()) {
            for (Contract c : contractRepository.findRunningForPlayers(players.stream().map(Player::getId).toList(),
                    ContractStatus.ACTIVE, today)) {
                running.merge(c.getPlayer().getId(), c, (x, y) -> x.getEndDate().isAfter(y.getEndDate()) ? x : y);
            }
        }
        return players.stream().map(p -> {
            Contract c = p.getClub() == null ? null : running.get(p.getId());
            return new TargetOption(p.getId(), name(p), p.getPosition() == null ? "" : p.getPosition().name(),
                    p.getClub() == null ? null : p.getClub().getName(), c != null, c == null ? null : c.getEndDate());
        }).toList();
    }

    public record TargetOption(Integer id, String name, String position, String clubName, boolean underContract,
                               LocalDate contractEnd) {
        public String label() {
            return name + " (" + position + ") - " + (underContract
                    ? clubName + ", contract until " + contractEnd.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                    : "FREE AGENT");
        }
    }

    /** AWAITING_PLAYER transfers whose player has no account (the admin can record the decision). */
    @Transactional(readOnly = true)
    public List<Transfer> waitingForPlayerWithoutAccount() {
        return transferRepository.findFullByStatus(TransferStatus.AWAITING_PLAYER).stream()
                .filter(t -> userRepository.findByPlayerId(t.getPlayer().getId()).isEmpty()).toList();
    }

    @Transactional(readOnly = true)
    public Transfer forClub(Integer transferId, Integer clubId) {
        Transfer t = load(transferId);
        boolean mine = t.getToClub().getId().equals(clubId) || (t.getFromClub() != null && t.getFromClub().getId().equals(clubId));
        if (!mine) {
            throw new AccessDeniedException("Transfer of another club");
        }
        return t;
    }

    // ===================================================================== helpers

    /** Conditional status change along TransferRules; returns the reloaded transfer. */
    private Transfer move(Transfer t, TransferStatus to, Integer userId) {
        TransferRules.checkMove(t.getStatus(), to);
        if (transferRepository.changeStatus(t.getId(), t.getStatus(), to) == 0) {
            throw new BusinessRuleException(Msg.t("error.transfer.thisTransferWasChangedBy"));
        }
        domainEvents.publishEvent(new et.epl.event.TransferStatusChangedEvent(t.getId(), t.getPlayer().getId(),
                t.getFromClub() == null ? null : t.getFromClub().getId(), t.getToClub().getId(), t.getStatus().name(), to.name(), userId));
        return transferRepository.findFull(t.getId()).orElseThrow();
    }

    private Transfer load(Integer id) {
        return transferRepository.findFull(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.transfer.transferNotFound")));
    }

    private static void requireDirector(UserPrincipal u) {
        if (u.getRole() != Role.DIRECTOR || u.getClubId() == null) {
            throw new AccessDeniedException("Only a club director");
        }
    }

    static String name(Player p) {
        return p.getFirstName() + " " + p.getLastName();
    }
}
