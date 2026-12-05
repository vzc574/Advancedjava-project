package et.epl.repository;

import et.epl.entity.AcademySession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AcademySessionRepository extends JpaRepository<AcademySession, Integer> {

    @Query("SELECT s FROM AcademySession s JOIN FETCH s.team t JOIN FETCH t.club WHERE s.id = :id")
    Optional<AcademySession> findFull(@Param("id") Integer id);

    @Query("SELECT s FROM AcademySession s JOIN FETCH s.team t WHERE t.club.id = :clubId ORDER BY s.sessionDate DESC, s.id DESC")
    List<AcademySession> findByClub(@Param("clubId") Integer clubId);

    /** Public youth results: match sessions with a score (no names). */
    @Query("SELECT s FROM AcademySession s JOIN FETCH s.team t WHERE t.club.id = :clubId "
            + "AND s.type = et.epl.entity.enums.AcademySessionType.MATCH AND s.score IS NOT NULL ORDER BY s.sessionDate DESC")
    List<AcademySession> findResultsOfClub(@Param("clubId") Integer clubId);
}
