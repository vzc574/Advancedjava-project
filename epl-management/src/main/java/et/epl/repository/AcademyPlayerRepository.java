package et.epl.repository;

import et.epl.entity.AcademyPlayer;
import et.epl.entity.enums.AcademyPlayerStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AcademyPlayerRepository extends JpaRepository<AcademyPlayer, Integer> {

    @Query("SELECT p FROM AcademyPlayer p JOIN FETCH p.club JOIN FETCH p.team LEFT JOIN FETCH p.promotedPlayer WHERE p.id = :id")
    Optional<AcademyPlayer> findFull(@Param("id") Integer id);

    @Query("SELECT p FROM AcademyPlayer p JOIN FETCH p.team WHERE p.club.id = :clubId ORDER BY p.status, p.lastName, p.firstName")
    List<AcademyPlayer> findByClub(@Param("clubId") Integer clubId);

    @Query("SELECT p FROM AcademyPlayer p WHERE p.team.id = :teamId AND p.status = :status ORDER BY p.lastName, p.firstName")
    List<AcademyPlayer> findByTeamAndStatus(@Param("teamId") Integer teamId, @Param("status") AcademyPlayerStatus status);

    /** Other academy registrations (any club) with the same name: the age-fraud check compares the date of birth. */
    @Query("SELECT p FROM AcademyPlayer p JOIN FETCH p.club WHERE LOWER(p.firstName) = LOWER(:first) AND LOWER(p.lastName) = LOWER(:last) "
            + "AND p.id <> :exceptId")
    List<AcademyPlayer> findSameName(@Param("first") String first, @Param("last") String last, @Param("exceptId") Integer exceptId);

    /** The academy player a professional registration came from ("Academy graduate of ..."). */
    @Query("SELECT p FROM AcademyPlayer p JOIN FETCH p.club WHERE p.promotedPlayer.id = :playerId")
    Optional<AcademyPlayer> findByPromotedPlayer(@Param("playerId") Integer playerId);
}
