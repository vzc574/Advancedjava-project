package et.epl.repository;

import et.epl.entity.Transfer;
import et.epl.entity.enums.TransferStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TransferRepository extends JpaRepository<Transfer, Integer> {

    // admin: transfer approvals
    List<Transfer> findByStatus(TransferStatus status);

    List<Transfer> findByPlayerIdOrderByTransferDateDesc(Integer playerId);

    // transfer history of one club
    @Query("SELECT t FROM Transfer t WHERE t.fromClub.id = :clubId OR t.toClub.id = :clubId ORDER BY t.transferDate DESC")
    List<Transfer> findByClub(@Param("clubId") Integer clubId);

    /** With player, clubs, agent and requester loaded (lists and details). */
    @Query("SELECT t FROM Transfer t JOIN FETCH t.player LEFT JOIN FETCH t.fromClub JOIN FETCH t.toClub "
            + "LEFT JOIN FETCH t.agent LEFT JOIN FETCH t.requestedBy LEFT JOIN FETCH t.listing WHERE t.id = :id")
    Optional<Transfer> findFull(@Param("id") Integer id);

    @Query("SELECT t FROM Transfer t JOIN FETCH t.player LEFT JOIN FETCH t.fromClub JOIN FETCH t.toClub "
            + "LEFT JOIN FETCH t.agent LEFT JOIN FETCH t.listing WHERE t.status = :status ORDER BY t.id")
    List<Transfer> findFullByStatus(@Param("status") TransferStatus status);

    /** market/my-bids: the club's transfers in progress (as buyer or seller). */
    @Query("SELECT t FROM Transfer t JOIN FETCH t.player LEFT JOIN FETCH t.fromClub JOIN FETCH t.toClub "
            + "WHERE (t.fromClub.id = :clubId OR t.toClub.id = :clubId) AND t.status IN :statuses ORDER BY t.id DESC")
    List<Transfer> findForClub(@Param("clubId") Integer clubId, @Param("statuses") Collection<TransferStatus> statuses);

    /** player/transfer-offers */
    @Query("SELECT t FROM Transfer t LEFT JOIN FETCH t.fromClub JOIN FETCH t.toClub LEFT JOIN FETCH t.agent "
            + "WHERE t.player.id = :playerId ORDER BY t.id DESC")
    List<Transfer> findForPlayer(@Param("playerId") Integer playerId);

    boolean existsByListingId(Integer listingId);

    Optional<Transfer> findByListingId(Integer listingId);

    /** Other open transfers of the same player (warning for the admin; blocks a new direct offer). */
    long countByPlayerIdAndStatusInAndIdNot(Integer playerId, Collection<TransferStatus> statuses, Integer id);

    boolean existsByPlayerIdAndStatusIn(Integer playerId, Collection<TransferStatus> statuses);

    long countByStatus(TransferStatus status);

    /**
     * Director dashboard: transfers waiting for THIS club - offers to answer as the selling club, and won
     * auctions / free-agent offers whose contract offer the club still has to enter.
     */
    @Query("SELECT COUNT(t) FROM Transfer t WHERE (t.fromClub.id = :clubId AND t.status = et.epl.entity.enums.TransferStatus.AWAITING_SELLER) "
            + "OR (t.toClub.id = :clubId AND t.status = et.epl.entity.enums.TransferStatus.AWAITING_PLAYER AND t.proposedMonthlyWage IS NULL)")
    long countWaitingForClub(@Param("clubId") Integer clubId);

    long countByToClubIdAndStatusIn(Integer clubId, Collection<TransferStatus> statuses);

    long countByPlayerIdAndStatus(Integer playerId, TransferStatus status);

    /**
     * A status change only when the transfer is still in the expected status (two people acting at the
     * same moment: the second one changes 0 rows and gets an error).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Transfer t SET t.status = :newStatus WHERE t.id = :id AND t.status = :expected")
    int changeStatus(@Param("id") Integer id, @Param("expected") TransferStatus expected,
                     @Param("newStatus") TransferStatus newStatus);
}
