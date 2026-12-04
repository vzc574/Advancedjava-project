package et.epl.repository;

import et.epl.entity.PlayerMatchStat;
import et.epl.entity.view.PlayerCareerStats;
import et.epl.entity.view.PlayerSeasonStats;
import et.epl.entity.view.TopScorer;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Needs migration_v2.sql (sample stats). Reads the four views and checks that an adjustment
 * can be saved although epl_app may only UPDATE the two adjustment columns. Rolled back afterwards.
 */
@SpringBootTest
@Transactional
class StatsViewsTest {

    @Autowired TopScorerRepository topScorers;
    @Autowired PlayerSeasonStatsRepository seasonStats;
    @Autowired PlayerCareerStatsRepository careerStats;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired PlayerFormRepository form;
    @Autowired PlayerMatchStatRepository matchStats;
    @Autowired ClubTrophyRepository clubTrophies;
    @Autowired EntityManager em;

    @Test
    void viewsReturnTheSampleData() {
        List<TopScorer> table = topScorers.findBySeasonOrderByPositionAscPlayerNameAsc("2026/27");
        assertEquals("Abel Tesfaye", table.get(0).getPlayerName());
        assertEquals(4L, table.get(0).getGoals());
        assertEquals(1L, table.get(0).getPosition());

        PlayerSeasonStats abel = seasonStats.findById("1-1-2026/27").orElseThrow();
        assertEquals(2L, abel.getAppearances());
        assertEquals(0, new BigDecimal("9.40").compareTo(abel.getAverageRating()));

        // career = this season (4 goals) + the demo season 2025/26 (db/demo/V10_1, Stage 13)
        PlayerCareerStats career = careerStats.findById(1).orElseThrow();
        assertEquals(jdbc.queryForObject("SELECT SUM(goals) FROM player_match_stats WHERE player_id = 1", Long.class),
                career.getGoals());
        assertTrue(career.getGoals() > 4L, "the 2025/26 goals count for the career");
        // form = average of the last 10 rated matches
        BigDecimal last10 = jdbc.queryForObject("""
                SELECT CAST(AVG(r) AS DECIMAL(4,2)) FROM (SELECT COALESCE(s.adjusted_rating, s.calculated_rating) AS r
                FROM player_match_stats s JOIN fixtures f ON f.id = s.fixture_id WHERE s.player_id = 1
                ORDER BY f.match_date DESC, f.id DESC LIMIT 10) t""", BigDecimal.class);
        assertEquals(0, last10.compareTo(form.findById(1).orElseThrow().getFormRating()));

        assertEquals(2, clubTrophies.findByClubIdOrderBySeasonDesc(1).size());
    }

    @Test
    void ratingAdjustmentOnlyUpdatesTheAllowedColumns() {
        PlayerMatchStat stat = matchStats.findByFixtureIdAndPlayerId(3, 4).orElseThrow();   // Yared, own goal, 5.3
        stat.setAdjustedRating(new BigDecimal("6.0"));
        stat.setAdjustmentReason("Own goal was a deflection - league review");
        stat.setGoals(99);   // ignored: goals is updatable = false
        em.flush();          // MySQL would refuse an UPDATE of any other column
        em.clear();

        PlayerMatchStat again = matchStats.findByFixtureIdAndPlayerId(3, 4).orElseThrow();
        assertEquals(0, new BigDecimal("6.0").compareTo(again.getFinalRating()));
        assertEquals(0, again.getGoals());
        // the view now uses the adjusted rating: (6.3 + 6.0) / 2 = 6.15
        assertEquals(0, new BigDecimal("6.15").compareTo(seasonStats.findById("4-1-2026/27").orElseThrow().getAverageRating()));
        assertTrue(again.getEnteredAt() != null);
    }
}
