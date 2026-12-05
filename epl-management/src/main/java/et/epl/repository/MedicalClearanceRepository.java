package et.epl.repository;

import et.epl.entity.MedicalClearance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface MedicalClearanceRepository extends JpaRepository<MedicalClearance, Integer> {

    @Query("SELECT c FROM MedicalClearance c LEFT JOIN FETCH c.record JOIN FETCH c.clearedBy WHERE c.player.id = :playerId "
            + "ORDER BY c.clearanceDate DESC, c.id DESC")
    List<MedicalClearance> findByPlayer(@Param("playerId") Integer playerId);

    /** Players (of the given ids) with a valid pre-season checkup: cleared CHECKUP since :since, not expired on :today. */
    @Query("SELECT DISTINCT c.player.id FROM MedicalClearance c WHERE c.player.id IN :playerIds AND c.cleared = true "
            + "AND c.record.type = et.epl.entity.enums.MedicalRecordType.CHECKUP AND c.clearanceDate >= :since "
            + "AND c.clearanceDate <= :today AND (c.validUntil IS NULL OR c.validUntil >= :today)")
    List<Integer> withValidCheckup(@Param("playerIds") Collection<Integer> playerIds, @Param("since") LocalDate since,
                                   @Param("today") LocalDate today);
}
