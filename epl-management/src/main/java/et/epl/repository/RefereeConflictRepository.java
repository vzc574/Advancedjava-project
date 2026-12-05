package et.epl.repository;

import et.epl.entity.RefereeConflict;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface RefereeConflictRepository extends JpaRepository<RefereeConflict, Integer> {

    @Query("SELECT c FROM RefereeConflict c JOIN FETCH c.club JOIN FETCH c.referee r JOIN FETCH r.user ORDER BY r.user.fullName, c.club.name")
    List<RefereeConflict> findAllFull();

    @Query("SELECT c FROM RefereeConflict c JOIN FETCH c.club WHERE c.referee.id = :refereeId ORDER BY c.club.name")
    List<RefereeConflict> findByReferee(@Param("refereeId") Integer refereeId);

    boolean existsByRefereeIdAndClubId(Integer refereeId, Integer clubId);
}
