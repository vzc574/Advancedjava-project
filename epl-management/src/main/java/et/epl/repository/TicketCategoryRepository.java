package et.epl.repository;

import et.epl.entity.TicketCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/** Ticket categories (Stage 15A). Seats are reserved and released ONLY with the two conditional UPDATEs below. */
public interface TicketCategoryRepository extends JpaRepository<TicketCategory, Integer> {

    List<TicketCategory> findByFixtureIdOrderByPriceDesc(Integer fixtureId);

    List<TicketCategory> findByFixtureIdInOrderByPriceDesc(Collection<Integer> fixtureIds);

    boolean existsByFixtureIdAndNameIgnoreCase(Integer fixtureId, String name);

    @Query("SELECT COALESCE(SUM(c.capacity), 0) FROM TicketCategory c WHERE c.fixture.id = :fixtureId")
    long totalCapacity(@Param("fixtureId") Integer fixtureId);

    /**
     * Takes {@code quantity} seats if they are still free: returns 1 (reserved) or 0 (not enough seats).
     * MySQL locks the row for the UPDATE, so concurrent buyers are checked one after the other: never oversold.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE ticket_categories SET sold = sold + :quantity WHERE id = :id AND sold + :quantity <= capacity",
            nativeQuery = true)
    int reserve(@Param("id") Integer id, @Param("quantity") int quantity);

    /** Gives seats back (expired, cancelled or refunded order). Never below 0. */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE ticket_categories SET sold = sold - :quantity WHERE id = :id AND sold >= :quantity",
            nativeQuery = true)
    int release(@Param("id") Integer id, @Param("quantity") int quantity);

    /** The current sold count straight from MySQL (the entity's value may be older). */
    @Query(value = "SELECT sold FROM ticket_categories WHERE id = :id", nativeQuery = true)
    Integer soldNow(@Param("id") Integer id);
}
