package et.epl.repository;

import et.epl.entity.view.TopScorer;
import org.springframework.data.domain.Pageable;

import java.util.List;

/** Read-only: MySQL view v_top_scorers. */
public interface TopScorerRepository extends ReadOnlyRepository<TopScorer, String> {

    // the top scorers table of a season
    List<TopScorer> findBySeasonOrderByPositionAscPlayerNameAsc(String season);

    List<TopScorer> findTop10BySeasonOrderByPositionAscPlayerNameAsc(String season);

    // first N of a season (PageRequest.of(0, N))
    List<TopScorer> findBySeasonOrderByPositionAscPlayerNameAsc(String season, Pageable page);

    // top scorers of one club in a season
    List<TopScorer> findBySeasonAndClubIdOrderByGoalsDescAssistsDescPlayerNameAsc(String season, Integer clubId, Pageable page);
}
