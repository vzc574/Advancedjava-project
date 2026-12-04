package et.epl.repository;

import et.epl.entity.TransferListing;
import et.epl.entity.enums.ListingStatus;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface TransferListingRepository extends JpaRepository<TransferListing, Integer> {

    // transfer market page
    List<TransferListing> findByStatusOrderByEndTimeAsc(ListingStatus status);

    // my listings
    List<TransferListing> findBySellingClubId(Integer clubId);

    // auctions that should be closed
    List<TransferListing> findByStatusAndEndTimeBefore(ListingStatus status, LocalDateTime time);

    /**
     * SELECT ... FOR UPDATE: the row stays locked until the transaction ends.
     * Every bid, the closing of the auction and the seller's cancel take this lock first, so two bids at the
     * same moment are handled one after the other and each sees the other's result.
     * Lock timeout 10 s (MySQL innodb_lock_wait_timeout is 50 s by default).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "10000"))
    @Query("SELECT l FROM TransferListing l JOIN FETCH l.player JOIN FETCH l.sellingClub WHERE l.id = :id")
    Optional<TransferListing> findByIdForUpdate(@Param("id") Integer id);

    @Query("SELECT l FROM TransferListing l JOIN FETCH l.player p JOIN FETCH l.sellingClub WHERE l.id = :id")
    Optional<TransferListing> findWithPlayer(@Param("id") Integer id);

    /** AuctionCloseScheduler: ids of OPEN auctions whose end time has passed. */
    @Query("SELECT l.id FROM TransferListing l WHERE l.status = :status AND l.endTime <= :now ORDER BY l.endTime")
    List<Integer> findIdsToClose(@Param("status") ListingStatus status, @Param("now") LocalDateTime now);

    boolean existsByPlayerIdAndStatus(Integer playerId, ListingStatus status);

    List<TransferListing> findByPlayerIdAndStatus(Integer playerId, ListingStatus status);

    /** market/my-bids: the club's own listings, newest first. */
    @Query("SELECT l FROM TransferListing l JOIN FETCH l.player WHERE l.sellingClub.id = :clubId ORDER BY l.startTime DESC")
    List<TransferListing> findOwn(@Param("clubId") Integer clubId);
}
