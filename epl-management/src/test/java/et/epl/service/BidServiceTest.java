package et.epl.service;

import et.epl.entity.Bid;
import et.epl.entity.Club;
import et.epl.entity.TransferListing;
import et.epl.entity.enums.ListingStatus;
import et.epl.entity.enums.Role;
import et.epl.repository.BidRepository;
import et.epl.repository.ClubRepository;
import et.epl.repository.TransferListingRepository;
import et.epl.repository.TransferQueries;
import et.epl.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.util.Optional;

import static et.epl.service.MarketTestData.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BidServiceTest {

    private final TransferListingRepository listings = mock(TransferListingRepository.class);
    private final BidRepository bids = mock(BidRepository.class);
    private final ClubRepository clubs = mock(ClubRepository.class);
    private final TransferWindowService window = mock(TransferWindowService.class);
    private final TransferQueries queries = mock(TransferQueries.class);
    private final MarketEvents events = mock(MarketEvents.class);
    private BidService service;

    private final Club seller = MarketTestData.club(2, "Ethiopian Coffee");
    private final Club buyer = MarketTestData.club(1, "Saint George");
    private final Club rival = MarketTestData.club(3, "Bahir Dar Kenema");
    private TransferListing listing;

    @BeforeEach
    void setUp() {
        service = new BidService(listings, bids, clubs, mock(UserRepository.class), window, queries, events,
                mock(AuditService.class), MarketTestData.app(), MarketTestData.CLOCK);
        listing = MarketTestData.listing(10, seller, 60 * 24);
        when(listings.findByIdForUpdate(10)).thenReturn(Optional.of(listing));
        when(clubs.findByIdForUpdate(1)).thenReturn(Optional.of(buyer));
        when(bids.findTop(10)).thenReturn(Optional.empty());
        when(queries.funds(eq(1), eq(10), any())).thenReturn(funds("5000000"));
    }

    private static TransferQueries.Funds funds(String available) {
        return new TransferQueries.Funds(new BigDecimal(available), BigDecimal.ZERO, new BigDecimal(available));
    }

    private void bid(String amount) {
        service.place(MarketTestData.director(3, 1), 10, new BigDecimal(amount), "ip");
    }

    @Test
    void firstBidAtStartingPriceIsAccepted() {
        bid("1000000");
        ArgumentCaptor<Bid> saved = ArgumentCaptor.forClass(Bid.class);
        verify(bids).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getAmount()).isEqualByComparingTo("1000000");
        assertThat(saved.getValue().getBiddingClub()).isSameAs(buyer);
        assertThat(listing.getEndTime()).isEqualTo(NOW.plusDays(1));   // not in the last 2 minutes: no extension
    }

    @Test
    void tooLowIsRefused() {
        assertThatThrownBy(() -> bid("999999.99")).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("at least ETB 1,000,000");
        when(bids.findTop(10)).thenReturn(Optional.of(MarketTestData.bid(1, listing, rival, "1200000", 8)));
        assertThatThrownBy(() -> bid("1205000")).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("at least ETB 1,210,000");
        verify(bids, never()).saveAndFlush(any());
    }

    @Test
    void ownClubIsRefused() {
        assertThatThrownBy(() -> service.place(MarketTestData.director(7, 2), 10, new BigDecimal("2000000"), "ip"))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("own club");
        verify(bids, never()).saveAndFlush(any());
    }

    @Test
    void onlyDirectorsBid() {
        assertThatThrownBy(() -> service.place(MarketTestData.user(5, Role.MANAGER, 1, null), 10, new BigDecimal("2000000"), "ip"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void closedOrEndedListingIsRefused() {
        listing.setStatus(ListingStatus.CLOSED);
        assertThatThrownBy(() -> bid("2000000")).isInstanceOf(BusinessRuleException.class).hasMessageContaining("ended");
        listing.setStatus(ListingStatus.OPEN);
        listing.setEndTime(NOW.minusSeconds(1));
        assertThatThrownBy(() -> bid("2000000")).isInstanceOf(BusinessRuleException.class).hasMessageContaining("ended");
        verify(bids, never()).saveAndFlush(any());
    }

    @Test
    void closedWindowIsRefused() {
        doThrow(new BusinessRuleException("Bidding is only possible while a transfer window is open."))
                .when(window).requireOpen(anyString());
        assertThatThrownBy(() -> bid("2000000")).isInstanceOf(BusinessRuleException.class).hasMessageContaining("window");
        verify(bids, never()).saveAndFlush(any());
    }

    @Test
    void notEnoughFundsIsRefused() {
        when(queries.funds(eq(1), eq(10), any())).thenReturn(funds("1500000"));
        assertThatThrownBy(() -> bid("1600000")).isInstanceOf(BusinessRuleException.class).hasMessageContaining("Not enough funds");
        verify(bids, never()).saveAndFlush(any());
        bid("1500000");   // exactly what is available: OK
        verify(bids).saveAndFlush(any());
    }

    @Test
    void clubAlreadyLeadingCannotRaiseItself() {
        when(bids.findTop(10)).thenReturn(Optional.of(MarketTestData.bid(1, listing, buyer, "1200000", 3)));
        assertThatThrownBy(() -> bid("1300000")).isInstanceOf(BusinessRuleException.class).hasMessageContaining("already has the highest bid");
    }

    @Test
    void bidInLastTwoMinutesExtendsEndTime() {
        listing.setEndTime(NOW.plusSeconds(90));
        BidService.BidResult r = service.place(MarketTestData.director(3, 1), 10, new BigDecimal("1000000"), "ip");
        assertThat(r.extended()).isTrue();
        assertThat(listing.getEndTime()).isEqualTo(NOW.plusSeconds(90).plusMinutes(2));
        verify(listings).save(listing);
        verify(events).bidPlaced(eq(10), any(), eq("Saint George"), eq(1), any(), eq(listing.getEndTime()), eq(0L), any(), eq(true));
    }

    @Test
    void bidJustOutsideTheWindowDoesNotExtend() {
        listing.setEndTime(NOW.plusMinutes(2));
        BidService.BidResult r = service.place(MarketTestData.director(3, 1), 10, new BigDecimal("1000000"), "ip");
        assertThat(r.extended()).isFalse();
        assertThat(BidService.inSnipingWindow(NOW, NOW.plusSeconds(119), 2)).isTrue();
        assertThat(BidService.inSnipingWindow(NOW, NOW.plusSeconds(120), 2)).isFalse();
    }
}
