package et.epl.repository;

import et.epl.entity.Trophy;
import et.epl.entity.enums.TrophyType;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TrophyRepository extends JpaRepository<Trophy, Integer> {

    Optional<Trophy> findByName(String name);

    List<Trophy> findByType(TrophyType type);
}
