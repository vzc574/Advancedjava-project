package et.epl.repository;

import et.epl.entity.Bid;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * bids is INSERT ONLY. Use save() with a NEW entity only.
 * Never call delete...() here: the database refuses it (no DELETE permission for epl_app).
 */
public interface BidRepository extends JpaRepository<Bid, Integer> {

    // bid history, highest first
    List<Bid> findByListingIdOrderByAmountDesc(Integer listingId);

    // current highest bid
    Optional<Bid> findFirstByListingIdOrderByAmountDesc(Integer listingId);

    // my bids page
    List<Bid> findByBiddingClubIdOrderByBidTimeDesc(Integer clubId);

    /** The winning bid: highest amount; on a tie (not possible with the increment rule) the earliest one. */
    @Query("SELECT b FROM Bid b JOIN FETCH b.biddingClub JOIN FETCH b.placedBy WHERE b.listing.id = :listingId "
            + "ORDER BY b.amount DESC, b.id ASC LIMIT 1")
    Optional<Bid> findTop(@Param("listingId") Integer listingId);

    /** Auction room: bid history, newest first. */
    @Query("SELECT b FROM Bid b JOIN FETCH b.biddingClub WHERE b.listing.id = :listingId ORDER BY b.id DESC")
    List<Bid> findHistory(@Param("listingId") Integer listingId);

    long countByListingId(Integer listingId);
}
