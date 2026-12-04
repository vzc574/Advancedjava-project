package et.epl.repository;

import et.epl.entity.AdSpace;
import et.epl.entity.Income;
import et.epl.entity.enums.AdSpaceStatus;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AdSpaceRepository extends JpaRepository<AdSpace, Integer> {

    List<AdSpace> findByClubId(Integer clubId);

    List<AdSpace> findByClubIdAndStatus(Integer clubId, AdSpaceStatus status);

    @EntityGraph(attributePaths = "income")
    List<AdSpace> findByClubIdOrderByLocationAscIdAsc(Integer clubId);

    /** Links the payment of the current sale ONCE (only while no payment is recorded for it). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE AdSpace a SET a.income = :income WHERE a.id = :id AND a.income IS NULL AND a.status = :sold")
    int linkPayment(@Param("id") Integer id, @Param("income") Income income, @Param("sold") AdSpaceStatus sold);
}
