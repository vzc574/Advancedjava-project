package et.epl.repository;

import et.epl.entity.Club;
import et.epl.entity.enums.LicenceStatus;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** Also: the bidding club's row is locked during a bid (see BidService). */
public interface ClubRepository extends JpaRepository<Club, Integer> {

    Optional<Club> findByName(String name);

    // clubs page, dropdowns
    List<Club> findAllByOrderByNameAsc();

    List<Club> findByLicenceStatus(LicenceStatus licenceStatus);

    /**
     * SELECT ... FOR UPDATE on the club row: a club's bids are checked against its money one after the other,
     * so two bids of the same club on two auctions cannot both use the same money. Always taken AFTER the
     * listing lock (same order everywhere = no deadlock).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Club c WHERE c.id = :id")
    Optional<Club> findByIdForUpdate(@Param("id") Integer id);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Integer id);

    @Query("SELECT c FROM Club c LEFT JOIN FETCH c.stadium ORDER BY c.name")
    List<Club> findAllWithStadium();
}
