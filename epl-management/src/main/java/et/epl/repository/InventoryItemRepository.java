package et.epl.repository;

import et.epl.entity.InventoryItem;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface InventoryItemRepository extends JpaRepository<InventoryItem, Integer> {

    // manager: inventory page
    List<InventoryItem> findByClubIdOrderByItemNameAsc(Integer clubId);

    // low stock alert
    @Query("SELECT i FROM InventoryItem i WHERE i.club.id = :clubId AND i.quantity <= i.minQuantity")
    List<InventoryItem> findLowStock(@Param("clubId") Integer clubId);

    /**
     * Take items out of the store - only if enough are there:
     * UPDATE ... SET quantity = quantity - ? WHERE id = ? AND quantity >= ?
     * Returns 0 when there is not enough stock, so the quantity can never go below 0, even with two users at once.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE InventoryItem i SET i.quantity = i.quantity - :q WHERE i.id = :id AND i.quantity >= :q")
    int takeOut(@Param("id") Integer id, @Param("q") int quantity);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE InventoryItem i SET i.quantity = i.quantity + :q WHERE i.id = :id")
    int putIn(@Param("id") Integer id, @Param("q") int quantity);

    /** Stock check: set the counted quantity, only if nobody changed the stock since it was read. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE InventoryItem i SET i.quantity = :counted WHERE i.id = :id AND i.quantity = :expected")
    int setCounted(@Param("id") Integer id, @Param("expected") int expected, @Param("counted") int counted);
}
