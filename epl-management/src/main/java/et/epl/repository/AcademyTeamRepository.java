package et.epl.repository;

import et.epl.entity.AcademyTeam;
import et.epl.entity.enums.AgeGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AcademyTeamRepository extends JpaRepository<AcademyTeam, Integer> {

    @Query("SELECT t FROM AcademyTeam t JOIN FETCH t.club LEFT JOIN FETCH t.headCoach WHERE t.id = :id")
    Optional<AcademyTeam> findFull(@Param("id") Integer id);

    @Query("SELECT t FROM AcademyTeam t LEFT JOIN FETCH t.headCoach WHERE t.club.id = :clubId "
            + "ORDER BY t.season DESC, t.ageGroup")
    List<AcademyTeam> findByClub(@Param("clubId") Integer clubId);

    @Query("SELECT t FROM AcademyTeam t LEFT JOIN FETCH t.headCoach WHERE t.club.id = :clubId AND t.season = :season ORDER BY t.ageGroup")
    List<AcademyTeam> findByClubAndSeason(@Param("clubId") Integer clubId, @Param("season") String season);

    boolean existsByClubIdAndAgeGroupAndSeason(Integer clubId, AgeGroup ageGroup, String season);

    long countByClubIdAndSeason(Integer clubId, String season);
}
