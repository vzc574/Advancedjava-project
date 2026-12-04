package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.dto.ListingForm;
import et.epl.entity.Bid;
import et.epl.entity.Contract;
import et.epl.entity.Player;
import et.epl.entity.Transfer;
import et.epl.entity.TransferListing;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ContractStatus;
import et.epl.entity.enums.ListingStatus;
import et.epl.entity.enums.PlayerDecision;
import et.epl.entity.enums.PlayerStatus;
import et.epl.entity.enums.Role;
import et.epl.entity.enums.SellerDecision;
import et.epl.entity.enums.TransferStatus;
import et.epl.repository.BidRepository;
import et.epl.repository.ClubRepository;
import et.epl.repository.ContractRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.TransferListingRepository;
import et.epl.repository.TransferQueries;
import et.epl.repository.TransferRepository;
import et.epl.security.UserPrincipal;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

/**
 * Auctions on the transfer market: listing a player, cancelling, the market and auction room views,
 * and closing an auction when its time is over (called by AuctionCloseScheduler, one transaction per auction).
 */
@Service
public class ListingService {

    private static final EnumSet<TransferStatus> OPEN_TRANSFER =
            EnumSet.of(TransferStatus.AWAITING_SELLER, TransferStatus.AWAITING_PLAYER, TransferStatus.PENDING);

    private final TransferListingRepository listingRepository;
    private final BidRepository bidRepository;
    private final PlayerRepository playerRepository;
    private final ContractRepository contractRepository;
    private final TransferRepository transferRepository;
    private final ClubRepository clubRepository;
    private final et.epl.repository.UserRepository userRepository;
    private final TransferWindowService windowService;
    private final TransferQueries queries;
    private final MarketEvents events;
    private final AuditService auditService;
    private final AppProperties app;
    private final SettingsService settings;
    private final Clock clock;

    public ListingService(TransferListingRepository listingRepository, BidRepository bidRepository,
                          PlayerRepository playerRepository, ContractRepository contractRepository,
                          TransferRepository transferRepository, ClubRepository clubRepository,
                          et.epl.repository.UserRepository userRepository, TransferWindowService windowService,
                          TransferQueries queries, MarketEvents events, AuditService auditService, AppProperties app, SettingsService settings,
                          Clock clock) {
        this.listingRepository = listingRepository;
        this.bidRepository = bidRepository;
        this.playerRepository = playerRepository;
        this.contractRepository = contractRepository;
        this.transferRepository = transferRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.windowService = windowService;
        this.queries = queries;
        this.events = events;
        this.auditService = auditService;
        this.app = app;
        this.settings = settings;
        this.clock = clock;
    }

    public static int age(LocalDate dateOfBirth, LocalDate today) {
        return dateOfBirth == null ? 0 : Period.between(dateOfBirth, today).getYears();
    }

    // ===================================================================== market

    public record MarketFilter(String position, Integer minAge, Integer maxAge, BigDecimal maxPrice, Integer clubId,
                               String sort) {
    }

    @Transactional(readOnly = true)
    public List<TransferQueries.MarketCard> market(MarketFilter f) {
        LocalDate today = LocalDate.now(clock);
        // age >= minAge  <=>  born on or before today - minAge years;  age <= maxAge  <=>  born after today - (maxAge+1) years
        LocalDate bornOnOrBefore = f.minAge() == null ? null : today.minusYears(f.minAge());
        LocalDate bornAfter = f.maxAge() == null ? null : today.minusYears(f.maxAge() + 1L);
        return queries.market(today, settings.currentSeason(), f.position(), bornAfter, bornOnOrBefore, f.maxPrice(), f.clubId(), f.sort());
    }

    /** "List a player": the director's own players that may be listed. */
    @Transactional(readOnly = true)
    public List<Player> listablePlayers(Integer clubId) {
        return playerRepository.findListable(clubId, LocalDate.now(clock));
    }

    // ===================================================================== list / cancel

    @Transactional
    public TransferListing create(UserPrincipal director, ListingForm form, String ip) {
        if (director.getRole() != Role.DIRECTOR) {
            throw new AccessDeniedException("Only a club director lists players");
        }
        Integer clubId = director.getClubId();
        windowService.requireOpen("Listing a player");
        int days = form.getDurationDays();
        if (days < 1 || days > app.market().maxListingDays()) {
            throw new BusinessRuleException(Msg.t("error.listing.anAuctionRuns1To", app.market().maxListingDays()));
        }
        if (form.getStartingPrice() == null || form.getStartingPrice().signum() <= 0) {
            throw new BusinessRuleException(Msg.t("error.listing.theStartingPriceMustBe"));
        }
        Player p = playerRepository.findById(form.getPlayerId()).orElseThrow(() -> new BusinessRuleException(Msg.t("error.listing.playerNotFound")));
        if (p.getClub() == null || !p.getClub().getId().equals(clubId)) {
            throw new AccessDeniedException("Player of another club");
        }
        LocalDate today = LocalDate.now(clock);
        if (p.getStatus() != PlayerStatus.ACTIVE) {
            throw new BusinessRuleException(Msg.t("error.listing.isOnlyActivePlayersCan", name(p), p.getStatus()));
        }
        if (contractRepository.findRunning(p.getId(), ContractStatus.ACTIVE, today).isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.listing.hasNoActiveContractSo", name(p)));
        }
        if (listingRepository.existsByPlayerIdAndStatus(p.getId(), ListingStatus.OPEN)) {
            throw new BusinessRuleException(Msg.t("error.listing.isAlreadyOnTheTransfer", name(p)));
        }
        if (transferRepository.existsByPlayerIdAndStatusIn(p.getId(), OPEN_TRANSFER)) {
            throw new BusinessRuleException(Msg.t("error.listing.isAlreadyInATransfer", name(p)));
        }
        BigDecimal increment = form.getMinIncrement() == null ? app.market().defaultMinIncrement() : form.getMinIncrement();
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);

        TransferListing l = new TransferListing();
        l.setPlayer(p);
        l.setSellingClub(clubRepository.getReferenceById(clubId));
        l.setStartingPrice(form.getStartingPrice());
        l.setMinIncrement(increment);
        l.setStartTime(now);
        l.setEndTime(now.plusDays(days));
        l.setStatus(ListingStatus.OPEN);
        listingRepository.saveAndFlush(l);
        auditService.log(director.getId(), AuditAction.CREATE, "transfer_listings", l.getId(), null,
                AuditJson.of("playerId", p.getId(), "startingPrice", l.getStartingPrice(), "minIncrement", increment,
                        "endTime", l.getEndTime(), "status", "OPEN"), ip);
        events.listed(l.getId());
        return l;
    }

    /** The seller cancels: only while OPEN and without any bid; a reason is required. */
    @Transactional
    public void cancel(UserPrincipal director, Integer listingId, String reason, String ip) {
        String clean = reason == null ? "" : reason.trim();
        if (clean.length() < 5) {
            throw new BusinessRuleException(Msg.t("error.listing.writeAReasonAtLeast"));
        }
        if (director.getRole() != Role.DIRECTOR) {
            throw new AccessDeniedException("Only a club director cancels listings");
        }
        TransferListing l = listingRepository.findByIdForUpdate(listingId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.listing.auctionNotFound")));
        if (!l.getSellingClub().getId().equals(director.getClubId())) {
            throw new AccessDeniedException("Listing of another club");
        }
        if (l.getStatus() != ListingStatus.OPEN) {
            throw new BusinessRuleException(Msg.t("error.listing.onlyAnOpenAuctionCan", l.getStatus()));
        }
        long bids = bidRepository.countByListingId(listingId);
        if (bids > 0) {
            throw new BusinessRuleException(Msg.t("error.listing.theAuctionAlreadyHasBid", bids));
        }
        l.setStatus(ListingStatus.CANCELLED);
        l.setCancelledReason(clean.length() > 255 ? clean.substring(0, 255) : clean);
        listingRepository.save(l);
        auditService.log(director.getId(), AuditAction.UPDATE, "transfer_listings", listingId, AuditJson.of("status", "OPEN"),
                AuditJson.of("status", "CANCELLED", "reason", clean), ip);
        events.auctionEnded(listingId, "CANCELLED", null, null);
    }

    // ===================================================================== closing

    /** What closing one auction did. */
    public record CloseResult(Integer listingId, boolean closed, Integer transferId, BigDecimal fee, String winnerClub) {
    }

    @Transactional(readOnly = true)
    public List<Integer> idsToClose() {
        return listingRepository.findIdsToClose(ListingStatus.OPEN, LocalDateTime.now(clock));
    }

    /**
     * Closes ONE auction if it is still OPEN and its end time has passed (the row is locked, so a last-second bid
     * and the closing cannot overlap). With bids: a transfer AWAITING_PLAYER for the highest bidder.
     * Safe to call twice: the second call sees CLOSED and does nothing (and transfers.listing_id is UNIQUE).
     */
    @Transactional
    public CloseResult closeIfDue(Integer listingId) {
        TransferListing l = listingRepository.findByIdForUpdate(listingId).orElse(null);
        LocalDateTime now = LocalDateTime.now(clock);
        if (l == null || l.getStatus() != ListingStatus.OPEN || l.getEndTime().isAfter(now)) {
            return new CloseResult(listingId, false, null, null, null);
        }
        Integer system = app.systemUserId();
        l.setStatus(ListingStatus.CLOSED);
        listingRepository.save(l);
        Optional<Bid> top = bidRepository.findTop(listingId);
        if (top.isEmpty()) {
            auditService.log(system, AuditAction.UPDATE, "transfer_listings", listingId, AuditJson.of("status", "OPEN"),
                    AuditJson.of("status", "CLOSED", "result", "UNSOLD"), null);
            events.auctionEnded(listingId, "CLOSED", null, null);
            return new CloseResult(listingId, true, null, null, null);
        }
        Bid win = top.get();
        auditService.log(system, AuditAction.UPDATE, "transfer_listings", listingId, AuditJson.of("status", "OPEN"),
                AuditJson.of("status", "CLOSED", "result", "SOLD", "winningClubId", win.getBiddingClub().getId(),
                        "amount", win.getAmount(), "bidId", win.getId()), null);
        if (transferRepository.existsByListingId(listingId)) {
            return new CloseResult(listingId, true, null, win.getAmount(), win.getBiddingClub().getName());
        }
        Transfer t = new Transfer();
        t.setPlayer(l.getPlayer());
        t.setFromClub(l.getSellingClub());
        t.setToClub(win.getBiddingClub());
        t.setListing(l);
        t.setFee(win.getAmount());
        t.setAgentCommission(BigDecimal.ZERO);
        t.setTransferDate(now.toLocalDate());
        t.setStatus(TransferStatus.AWAITING_PLAYER);
        t.setPlayerDecision(PlayerDecision.PENDING);
        t.setSellerDecision(SellerDecision.NOT_NEEDED);
        t.setRequestedBy(win.getPlacedBy());
        transferRepository.saveAndFlush(t);
        auditService.log(system, AuditAction.CREATE, "transfers", t.getId(), null,
                AuditJson.of("listingId", listingId, "playerId", l.getPlayer().getId(), "fromClubId", l.getSellingClub().getId(),
                        "toClubId", win.getBiddingClub().getId(), "fee", win.getAmount(), "status", "AWAITING_PLAYER"), null);
        events.auctionEnded(listingId, "CLOSED", win.getBiddingClub().getName(), win.getAmount());
        return new CloseResult(listingId, true, t.getId(), win.getAmount(), win.getBiddingClub().getName());
    }

    // ===================================================================== auction room

    public record BidRow(Integer clubId, String clubName, BigDecimal amount, LocalDateTime bidTime) {
    }

    public record AuctionView(TransferListing listing, Player player, String sellingClub, int age,
                              TransferQueries.Stats stats, Contract contract, BigDecimal currentPrice,
                              BigDecimal minNextBid, String leadingClub, Integer leadingClubId, List<BidRow> history,
                              boolean live, boolean own, String cannotBidReason, TransferQueries.Funds funds,
                              LocalDateTime serverTime, TransferWindowService.Banner window, Transfer transfer) {
        public boolean canBid() {
            return cannotBidReason == null;
        }
    }

    /** The auction room for the logged-in user (both DIRECTOR and MANAGER may watch). */
    @Transactional(readOnly = true)
    public AuctionView auction(Integer listingId, UserPrincipal user) {
        TransferListing l = listingRepository.findWithPlayer(listingId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.listing.auctionNotFound")));
        Player p = l.getPlayer();
        LocalDateTime now = LocalDateTime.now(clock);
        List<BidRow> history = history(listingId);
        BidRow top = bidRepository.findTop(listingId)
                .map(b -> new BidRow(b.getBiddingClub().getId(), b.getBiddingClub().getName(), b.getAmount(), b.getBidTime()))
                .orElse(null);
        BigDecimal highest = top == null ? null : top.amount();
        boolean live = l.getStatus() == ListingStatus.OPEN && now.isBefore(l.getEndTime());
        boolean own = l.getSellingClub().getId().equals(user.getClubId());
        TransferWindowService.Banner window = windowService.banner();
        String reason = null;
        if (!live) {
            reason = l.getStatus() == ListingStatus.CANCELLED ? "The seller cancelled this auction." : "This auction has ended.";
        } else if (own) {
            reason = "This is your own club's player - you cannot bid.";
        } else if (user.getRole() != Role.DIRECTOR) {
            reason = "Only a club director can place bids. Managers can follow the auction.";
        } else if (!window.open()) {
            reason = "The transfer window is closed: bids are not possible now.";
        } else if (top != null && top.clubId().equals(user.getClubId())) {
            reason = "Your club has the highest bid.";
        }
        TransferQueries.Funds funds = user.getRole() == Role.DIRECTOR && !own
                ? queries.funds(user.getClubId(), listingId, null) : null;
        Transfer transfer = l.getStatus() == ListingStatus.CLOSED
                ? transferRepository.findByListingId(listingId).orElse(null) : null;
        return new AuctionView(l, p, l.getSellingClub().getName(), age(p.getDateOfBirth(), now.toLocalDate()),
                queries.stats(p.getId(), l.getSellingClub().getId(), settings.currentSeason()),
                contractRepository.findRunning(p.getId(), ContractStatus.ACTIVE, now.toLocalDate()).orElse(null),
                highest == null ? l.getStartingPrice() : highest,
                TransferRules.minNextBid(l.getStartingPrice(), highest, l.getMinIncrement()),
                top == null ? null : top.clubName(), top == null ? null : top.clubId(), history, live, own, reason, funds,
                now, window, transfer);
    }

    /** GET /market/auction/{id}/status: the polling fallback when the WebSocket is not available. */
    public record AuctionStatus(Integer listingId, String status, boolean live, BigDecimal currentPrice, String leadingClub,
                                Integer leadingClubId, long bidCount, String endTime, BigDecimal minNextBid,
                                String serverTime, List<BidRow> bids) {
    }

    @Transactional(readOnly = true)
    public AuctionStatus status(Integer listingId) {
        TransferListing l = listingRepository.findById(listingId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.listing.auctionNotFound")));
        LocalDateTime now = LocalDateTime.now(clock);
        Optional<Bid> top = bidRepository.findTop(listingId);
        BigDecimal highest = top.map(Bid::getAmount).orElse(null);
        List<BidRow> history = history(listingId);
        return new AuctionStatus(listingId, l.getStatus().name(), l.getStatus() == ListingStatus.OPEN && now.isBefore(l.getEndTime()),
                highest == null ? l.getStartingPrice() : highest, top.map(b -> b.getBiddingClub().getName()).orElse(null),
                top.map(b -> b.getBiddingClub().getId()).orElse(null), history.size(), l.getEndTime().toString(),
                TransferRules.minNextBid(l.getStartingPrice(), highest, l.getMinIncrement()), now.toString(), history);
    }

    private List<BidRow> history(Integer listingId) {
        return bidRepository.findHistory(listingId).stream()
                .map(b -> new BidRow(b.getBiddingClub().getId(), b.getBiddingClub().getName(), b.getAmount(), b.getBidTime()))
                .toList();
    }

    private static String name(Player p) {
        return p.getFirstName() + " " + p.getLastName();
    }
}
