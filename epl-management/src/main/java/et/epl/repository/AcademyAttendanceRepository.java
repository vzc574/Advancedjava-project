package et.epl.repository;

import et.epl.entity.AcademyAttendance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AcademyAttendanceRepository extends JpaRepository<AcademyAttendance, Integer> {

    @Query("SELECT a FROM AcademyAttendance a WHERE a.session.id = :sessionId")
    List<AcademyAttendance> findBySession(@Param("sessionId") Integer sessionId);

    Optional<AcademyAttendance> findBySessionIdAndPlayerId(Integer sessionId, Integer playerId);

    /** Per player: sessions recorded, sessions present. Rows: player id, total, present. */
    @Query("SELECT a.player.id, COUNT(a), SUM(CASE WHEN a.present = true THEN 1 ELSE 0 END) FROM AcademyAttendance a "
            + "WHERE a.player.club.id = :clubId GROUP BY a.player.id")
    List<Object[]> ratesOfClub(@Param("clubId") Integer clubId);
}
