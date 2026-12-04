package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.entity.Bid;
import et.epl.entity.Club;
import et.epl.entity.Player;
import et.epl.entity.TransferListing;
import et.epl.entity.User;
import et.epl.entity.enums.ListingStatus;
import et.epl.entity.enums.PlayerStatus;
import et.epl.entity.enums.Role;
import et.epl.security.UserPrincipal;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Shared test objects for the Stage 10 unit tests. "Now" is 03/12/2026 12:00 league time. */
final class MarketTestData {

    static final ZoneId ZONE = ZoneId.of("Africa/Addis_Ababa");
    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-03T09:00:00Z"), ZONE);
    static final LocalDateTime NOW = LocalDateTime.now(CLOCK);

    private MarketTestData() {
    }

    static AppProperties app() {
        AppProperties app = mock(AppProperties.class);
        when(app.market()).thenReturn(new AppProperties.Market(new BigDecimal("10000"), 2, 2, 14, 10, 5, false));
        when(app.systemUserId()).thenReturn(999);
        when(app.currentSeason()).thenReturn("2026/27");
        return app;
    }

    static Club club(int id, String name) {
        Club c = new Club();
        c.setId(id);
        c.setName(name);
        return c;
    }

    static UserPrincipal director(int userId, int clubId) {
        return new UserPrincipal(userId, "d" + userId, "x", "Director " + userId, Role.DIRECTOR, clubId, "Club " + clubId,
                null, true, true);
    }

    static UserPrincipal user(int userId, Role role, Integer clubId, Integer playerId) {
        return new UserPrincipal(userId, "u" + userId, "x", "User " + userId, role, clubId, "Club", playerId, true, true);
    }

    static Player player(int id, Club club) {
        Player p = new Player();
        p.setId(id);
        p.setFirstName("Surafel");
        p.setLastName("Haile");
        p.setClub(club);
        p.setStatus(PlayerStatus.ACTIVE);
        return p;
    }

    /** OPEN auction of player 5 by club 2: starting 1,000,000, increment 10,000, ends in 'minutesLeft'. */
    static TransferListing listing(int id, Club seller, long minutesLeft) {
        TransferListing l = new TransferListing();
        l.setId(id);
        l.setPlayer(player(5, seller));
        l.setSellingClub(seller);
        l.setStartingPrice(new BigDecimal("1000000"));
        l.setMinIncrement(new BigDecimal("10000"));
        l.setStartTime(NOW.minusDays(3));
        l.setEndTime(NOW.plusMinutes(minutesLeft));
        l.setStatus(ListingStatus.OPEN);
        return l;
    }

    static Bid bid(int id, TransferListing l, Club club, String amount, int userId) {
        Bid b = new Bid();
        b.setId(id);
        b.setListing(l);
        b.setBiddingClub(club);
        User u = new User();
        u.setId(userId);
        b.setPlacedBy(u);
        b.setAmount(new BigDecimal(amount));
        return b;
    }
}
