package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.entity.Bid;
import et.epl.entity.Club;
import et.epl.entity.TransferListing;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ListingStatus;
import et.epl.entity.enums.Role;
import et.epl.repository.BidRepository;
import et.epl.repository.ClubRepository;
import et.epl.repository.TransferListingRepository;
import et.epl.repository.TransferQueries;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Bids. Everything happens in ONE transaction:
 * <ol>
 *   <li>lock the listing row (SELECT ... FOR UPDATE) - a second bid on the same auction waits here;</li>
 *   <li>lock the bidding club's row - a second bid of the same club (other auction) waits here, so the money
 *       check below always sees the club's other bids;</li>
 *   <li>check the rules, insert the bid (bids is INSERT ONLY), maybe extend the end time (anti-sniping);</li>
 *   <li>after COMMIT: push the new bid to everyone watching (MarketEvents).</li>
 * </ol>
 * READ COMMITTED: every query after the locks sees what the previous bidder committed.
 */
@Service
public class BidService {

    private final TransferListingRepository listingRepository;
    private final BidRepository bidRepository;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final TransferWindowService windowService;
    private final TransferQueries queries;
    private final MarketEvents events;
    private final AuditService auditService;
    private final AppProperties app;
    private final Clock clock;

    public BidService(TransferListingRepository listingRepository, BidRepository bidRepository,
                      ClubRepository clubRepository, UserRepository userRepository, TransferWindowService windowService,
                      TransferQueries queries, MarketEvents events, AuditService auditService, AppProperties app,
                      Clock clock) {
        this.listingRepository = listingRepository;
        this.bidRepository = bidRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.windowService = windowService;
        this.queries = queries;
        this.events = events;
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

    public record BidResult(Integer bidId, BigDecimal amount, LocalDateTime endTime, boolean extended,
                            BigDecimal minNextBid) {
    }

    /** true when a bid at 'now' is inside the last N minutes before 'end' (anti-sniping). */
    public static boolean inSnipingWindow(LocalDateTime now, LocalDateTime end, int minutes) {
        return Duration.between(now, end).compareTo(Duration.ofMinutes(minutes)) < 0;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BidResult place(UserPrincipal user, Integer listingId, BigDecimal amount, String ip) {
        if (user.getRole() != Role.DIRECTOR || user.getClubId() == null) {
            throw new AccessDeniedException("Only a club director can place bids");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new BusinessRuleException(Msg.t("error.bid.enterABidOfMore"));
        }
        Integer clubId = user.getClubId();

        // 1 + 2: the locks, always in this order (listing, then club)
        TransferListing l = listingRepository.findByIdForUpdate(listingId)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.bid.auctionNotFound")));
        if (l.getSellingClub().getId().equals(clubId)) {
            throw new BusinessRuleException(Msg.t("error.bid.youCannotBidOnYour"));
        }
        Club club = clubRepository.findByIdForUpdate(clubId).orElseThrow(() -> new AccessDeniedException("No club"));

        // 3: the rules
        LocalDateTime now = LocalDateTime.now(clock);
        if (l.getStatus() != ListingStatus.OPEN || !now.isBefore(l.getEndTime())) {
            throw new BusinessRuleException(Msg.t("error.bid.thisAuctionHasEnded"));
        }
        windowService.requireOpen("Bidding");
        Bid top = bidRepository.findTop(listingId).orElse(null);
        if (top != null && top.getBiddingClub().getId().equals(clubId)) {
            throw new BusinessRuleException(Msg.t("error.bid.yourClubAlreadyHasThe", Money.format(top.getAmount())));
        }
        BigDecimal min = TransferRules.minNextBid(l.getStartingPrice(), top == null ? null : top.getAmount(), l.getMinIncrement());
        if (amount.compareTo(min) < 0) {
            throw new BusinessRuleException(Msg.t("error.bid.yourBidMustBeAt", Money.format(min), (top == null ? " (the starting price)." : " (highest bid + minimum increment).")));
        }
        TransferQueries.Funds funds = queries.funds(clubId, listingId, null);
        if (amount.compareTo(funds.available()) > 0) {
            throw new BusinessRuleException(Msg.t("error.bid.notEnoughFundsYourClub", Money.format(funds.available()), Money.format(funds.balance()), Money.format(funds.committed())));
        }
        boolean extended = inSnipingWindow(now, l.getEndTime(), app.market().antiSnipingMinutes());
        LocalDateTime oldEnd = l.getEndTime();
        if (extended) {
            l.setEndTime(oldEnd.plusMinutes(app.market().extendMinutes()));
            listingRepository.save(l);
        }

        Bid b = new Bid();
        b.setListing(l);
        b.setBiddingClub(club);
        b.setPlacedBy(userRepository.getReferenceById(user.getId()));
        b.setAmount(amount);
        bidRepository.saveAndFlush(b);

        auditService.log(user.getId(), AuditAction.CREATE, "bids", b.getId(), null,
                AuditJson.of("listingId", listingId, "clubId", clubId, "amount", amount,
                        "previousHighest", top == null ? null : top.getAmount(),
                        "endTime", l.getEndTime(), "extended", extended), ip);
        if (extended) {
            auditService.log(user.getId(), AuditAction.UPDATE, "transfer_listings", listingId,
                    AuditJson.of("endTime", oldEnd), AuditJson.of("endTime", l.getEndTime(), "reason", "anti-sniping"), ip);
        }
        BigDecimal next = TransferRules.minNextBid(l.getStartingPrice(), amount, l.getMinIncrement());
        long count = bidRepository.countByListingId(listingId);
        events.bidPlaced(listingId, amount, club.getName(), clubId, b.getBidTime() == null ? now : b.getBidTime(),
                l.getEndTime(), count, next, extended);
        if (top != null) {
            domainEvents.publishEvent(new et.epl.event.AuctionOutbidEvent(listingId, l.getPlayer().getId(),
                    top.getBiddingClub().getId(), clubId, amount));
        }
        return new BidResult(b.getId(), amount, l.getEndTime(), extended, next);
    }
}
