package et.epl.repository;

import et.epl.entity.ClubTrophy;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ClubTrophyRepository extends JpaRepository<ClubTrophy, Integer> {

    // club page: trophy cabinet, newest first
    List<ClubTrophy> findByClubIdOrderBySeasonDesc(Integer clubId);

    // winner of a trophy in a season
    Optional<ClubTrophy> findByTrophyIdAndSeason(Integer trophyId, String season);

    long countByClubId(Integer clubId);
}
