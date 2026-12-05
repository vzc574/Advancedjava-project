package et.epl.repository;

import et.epl.entity.AcademyAccessLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AcademyAccessLogRepository extends JpaRepository<AcademyAccessLog, Long> {

    @Query("SELECT l FROM AcademyAccessLog l JOIN FETCH l.user WHERE l.player.id = :playerId ORDER BY l.at DESC, l.id DESC")
    List<AcademyAccessLog> findByPlayer(@Param("playerId") Integer playerId);
}
