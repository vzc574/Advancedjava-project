package et.epl.repository;

import et.epl.entity.StockMovement;
import et.epl.entity.enums.MovementType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * stock_movements is INSERT ONLY. Use save() with a NEW entity only.
 * Never call delete...() here: the database refuses it (no DELETE permission for epl_app).
 */
public interface StockMovementRepository extends JpaRepository<StockMovement, Integer> {

    List<StockMovement> findByItemIdOrderByDateDesc(Integer itemId);

    List<StockMovement> findByItemClubIdOrderByDateDesc(Integer clubId);

    /** How many of an item a staff user still holds (issued - returned). */
    @Query("SELECT COALESCE(SUM(CASE WHEN m.type = 'ISSUED' THEN m.quantity WHEN m.type = 'RETURNED' THEN -m.quantity ELSE 0 END), 0) "
            + "FROM StockMovement m WHERE m.item.id = :itemId AND m.issuedTo.id = :userId")
    long heldByUser(@Param("itemId") Integer itemId, @Param("userId") Integer userId);

    /** How many of an item a player still holds (issued - returned). */
    @Query("SELECT COALESCE(SUM(CASE WHEN m.type = 'ISSUED' THEN m.quantity WHEN m.type = 'RETURNED' THEN -m.quantity ELSE 0 END), 0) "
            + "FROM StockMovement m WHERE m.item.id = :itemId AND m.issuedToPlayer.id = :playerId")
    long heldByPlayer(@Param("itemId") Integer itemId, @Param("playerId") Integer playerId);

    /**
     * "Who has what": per item and person, issued - returned, only where it is above 0.
     * Rows: [item name, person name, 'P' or 'U', person id, item id, quantity held].
     */
    @Query("SELECT i.itemName, COALESCE(CONCAT(p.firstName, ' ', p.lastName), u.fullName), "
            + "CASE WHEN p.id IS NOT NULL THEN 'P' ELSE 'U' END, COALESCE(p.id, u.id), i.id, "
            + "SUM(CASE WHEN m.type = 'ISSUED' THEN m.quantity ELSE -m.quantity END) "
            + "FROM StockMovement m JOIN m.item i LEFT JOIN m.issuedToPlayer p LEFT JOIN m.issuedTo u "
            + "WHERE i.club.id = :clubId AND m.type IN ('ISSUED', 'RETURNED') "
            + "GROUP BY i.id, i.itemName, p.id, p.firstName, p.lastName, u.id, u.fullName "
            + "HAVING SUM(CASE WHEN m.type = 'ISSUED' THEN m.quantity ELSE -m.quantity END) > 0 "
            + "ORDER BY i.itemName")
    List<Object[]> whoHasWhat(@Param("clubId") Integer clubId);

    /** Movement history; every filter optional (null = all). */
    @Query("SELECT m FROM StockMovement m JOIN FETCH m.item i JOIN FETCH m.recordedBy LEFT JOIN FETCH m.issuedTo "
            + "LEFT JOIN FETCH m.issuedToPlayer WHERE i.club.id = :clubId "
            + "AND (:itemId IS NULL OR i.id = :itemId) AND (:type IS NULL OR m.type = :type) "
            + "AND (:userId IS NULL OR m.issuedTo.id = :userId) AND (:playerId IS NULL OR m.issuedToPlayer.id = :playerId) "
            + "AND (:fromTime IS NULL OR m.date >= :fromTime) AND (:toTime IS NULL OR m.date < :toTime) "
            + "ORDER BY m.date DESC, m.id DESC")
    List<StockMovement> history(@Param("clubId") Integer clubId, @Param("itemId") Integer itemId,
                                @Param("type") MovementType type, @Param("userId") Integer userId,
                                @Param("playerId") Integer playerId, @Param("fromTime") LocalDateTime fromTime,
                                @Param("toTime") LocalDateTime toTime);
}
