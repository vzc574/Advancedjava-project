package et.epl;

import et.epl.service.BidService;
import et.epl.service.BusinessRuleException;
import et.epl.security.UserPrincipal;
import et.epl.entity.enums.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Two directors bid the SAME amount at the same moment: the PESSIMISTIC_WRITE lock on the listing makes the second
 * wait until the first commits; it then sees the new highest bid and is refused ("at least ..."). Exactly one bid is saved.
 *
 * NOT rolled back (two threads = two real transactions, and bids is insert-only for epl_app). The test leaves one
 * auction of player 2 (Saint George) with one bid; afterwards the auction is set to CANCELLED with the reason
 * "Concurrency test", so it is not shown on the market and does not count against the bidder's funds.
 */
@SpringBootTest
class BidConcurrencyTest {

    @Autowired BidService bidService;
    @Autowired JdbcTemplate jdbc;

    private Integer listingId;

    @AfterEach
    void cancelTestAuction() {
        if (listingId != null) {
            jdbc.update("UPDATE transfer_listings SET status = 'CANCELLED', cancelled_reason = 'Concurrency test' WHERE id = ?",
                    listingId);
        }
    }

    private static UserPrincipal director(int userId, int clubId) {
        return new UserPrincipal(userId, "director", "x", "Director", Role.DIRECTOR, clubId, "Club", null, true, true);
    }

    @Test
    void twoSimultaneousBidsOnlyOneAccepted() throws Exception {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("INSERT INTO transfer_listings (player_id, selling_club_id, starting_price, "
                    + "min_increment, start_time, end_time, status) VALUES (2, 1, 300000, 10000, NOW() - INTERVAL 1 HOUR, "
                    + "NOW() + INTERVAL 1 DAY, 'OPEN')", Statement.RETURN_GENERATED_KEYS);
            return ps;
        }, key);
        listingId = key.getKey().intValue();

        BigDecimal amount = new BigDecimal("300000");
        List<UserPrincipal> bidders = List.of(director(7, 2), director(8, 3));   // director2 (Coffee), director3 (Kenema)
        CountDownLatch ready = new CountDownLatch(bidders.size());
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(bidders.size());
        List<Future<Object>> results = new ArrayList<>();
        for (UserPrincipal d : bidders) {
            results.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                try {
                    return bidService.place(d, listingId, amount, "127.0.0.1");
                } catch (Exception e) {
                    return e;
                }
            }));
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        go.countDown();
        int accepted = 0;
        int refused = 0;
        for (Future<Object> f : results) {
            Object r = f.get(30, TimeUnit.SECONDS);
            if (r instanceof BidService.BidResult) {
                accepted++;
            } else {
                assertInstanceOf(BusinessRuleException.class, r, String.valueOf(r));
                assertTrue(((Exception) r).getMessage().contains("at least ETB 310,000"), ((Exception) r).getMessage());
                refused++;
            }
        }
        pool.shutdown();
        assertEquals(1, accepted);
        assertEquals(1, refused);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM bids WHERE listing_id = ?", Integer.class, listingId));
    }
}
