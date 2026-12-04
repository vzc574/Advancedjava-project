package et.epl.repository;

import et.epl.entity.PlayerAward;
import et.epl.entity.enums.AwardType;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PlayerAwardRepository extends JpaRepository<PlayerAward, Integer> {

    List<PlayerAward> findByPlayerIdOrderBySeasonDesc(Integer playerId);

    List<PlayerAward> findBySeasonOrderByAwardAsc(String season);

    List<PlayerAward> findByAwardAndSeason(AwardType award, String season);
}
