package et.epl.repository;

import et.epl.entity.MedicalAccessLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MedicalAccessLogRepository extends JpaRepository<MedicalAccessLog, Long> {

    @Query("SELECT l FROM MedicalAccessLog l JOIN FETCH l.user WHERE l.player.id = :playerId ORDER BY l.at DESC, l.id DESC")
    List<MedicalAccessLog> findByPlayer(@Param("playerId") Integer playerId);
}
