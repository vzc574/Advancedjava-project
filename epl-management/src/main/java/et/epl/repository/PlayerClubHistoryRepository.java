package et.epl.repository;

import et.epl.entity.PlayerClubHistory;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PlayerClubHistoryRepository extends JpaRepository<PlayerClubHistory, Integer> {

    // career: newest spell first
    List<PlayerClubHistory> findByPlayerIdOrderByFromDateDesc(Integer playerId);

    // the open spell (still at the club)
    Optional<PlayerClubHistory> findFirstByPlayerIdAndToDateIsNull(Integer playerId);
}
