package et.epl.repository;

import et.epl.entity.FitnessTest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface FitnessTestRepository extends JpaRepository<FitnessTest, Integer> {

    @Query("SELECT t FROM FitnessTest t WHERE t.player.id = :playerId ORDER BY t.testType, t.testDate, t.id")
    List<FitnessTest> findByPlayer(@Param("playerId") Integer playerId);

    @Query("SELECT t FROM FitnessTest t JOIN FETCH t.player p WHERE p.club.id = :clubId ORDER BY t.testDate DESC, t.id DESC")
    List<FitnessTest> findByClub(@Param("clubId") Integer clubId);
}
