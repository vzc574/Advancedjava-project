package et.epl.repository;

import et.epl.entity.Budget;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BudgetRepository extends JpaRepository<Budget, Integer> {

    List<Budget> findByClubIdAndSeason(Integer clubId, String season);

    Optional<Budget> findByClubIdAndSeasonAndCategory(Integer clubId, String season, String category);

    /** Every club's budget lines of a season (the alert rules read all clubs at once). */
    @org.springframework.data.jpa.repository.Query("SELECT b FROM Budget b JOIN FETCH b.club WHERE b.season = :season")
    List<Budget> findBySeasonWithClub(@org.springframework.data.repository.query.Param("season") String season);
}
