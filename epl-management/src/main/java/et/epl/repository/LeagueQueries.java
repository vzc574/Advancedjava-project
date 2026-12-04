package et.epl.repository;

import et.epl.dto.FixtureRow;
import et.epl.dto.StandingRow;
import et.epl.entity.enums.FixtureStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only SQL for fixtures and the league table, used by the public pages and the dashboards.
 * Totals are calculated by MySQL (the view v_standings, window functions); Java only sorts the few result rows.
 * It joins the running @Transactional (JpaTransactionManager shares the JDBC connection).
 */
@Repository
public class LeagueQueries {

    private final NamedParameterJdbcTemplate jdbc;

    public LeagueQueries(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    private static final String FIXTURE_SELECT = """
            SELECT f.id, f.season, f.week, f.match_date, f.home_club_id, hc.name AS home_name,
                   f.away_club_id, ac.name AS away_name, f.home_score, f.away_score, s.name AS stadium_name, f.status
            FROM fixtures f
            JOIN clubs hc ON hc.id = f.home_club_id
            JOIN clubs ac ON ac.id = f.away_club_id
            LEFT JOIN stadiums s ON s.id = f.stadium_id
            """;

    static final RowMapper<FixtureRow> FIXTURE = (rs, i) -> new FixtureRow(
            rs.getInt("id"), rs.getString("season"), rs.getInt("week"),
            rs.getObject("match_date", LocalDateTime.class),
            rs.getInt("home_club_id"), rs.getString("home_name"),
            rs.getInt("away_club_id"), rs.getString("away_name"),
            (Integer) rs.getObject("home_score"), (Integer) rs.getObject("away_score"),
            rs.getString("stadium_name"), FixtureStatus.valueOf(rs.getString("status")));

    /** Fixtures of a season; week and clubId are optional (null = all). Ordered by week, then kick-off. */
    public List<FixtureRow> fixtures(String season, Integer week, Integer clubId) {
        return jdbc.query(FIXTURE_SELECT + """
                WHERE f.season = :season
                  AND (:week IS NULL OR f.week = :week)
                  AND (:clubId IS NULL OR f.home_club_id = :clubId OR f.away_club_id = :clubId)
                ORDER BY f.week, f.match_date, f.id
                """, new MapSqlParameterSource("season", season).addValue("week", week).addValue("clubId", clubId), FIXTURE);
    }

    /** The next SCHEDULED matches of a club from now on. */
    public List<FixtureRow> nextFixturesOfClub(Integer clubId, LocalDateTime now, int limit) {
        return jdbc.query(FIXTURE_SELECT + """
                WHERE f.status = 'SCHEDULED' AND f.match_date >= :now
                  AND (f.home_club_id = :clubId OR f.away_club_id = :clubId)
                ORDER BY f.match_date, f.id LIMIT :limit
                """, new MapSqlParameterSource("clubId", clubId).addValue("now", now).addValue("limit", limit), FIXTURE);
    }

    /** The last PLAYED matches of a club, newest first. */
    public List<FixtureRow> lastResultsOfClub(Integer clubId, int limit) {
        return jdbc.query(FIXTURE_SELECT + """
                WHERE f.status = 'PLAYED' AND (f.home_club_id = :clubId OR f.away_club_id = :clubId)
                ORDER BY f.match_date DESC, f.id DESC LIMIT :limit
                """, new MapSqlParameterSource("clubId", clubId).addValue("limit", limit), FIXTURE);
    }

    /** Every season that has fixtures, newest first. */
    public List<String> seasons() {
        return jdbc.queryForList("SELECT DISTINCT season FROM fixtures ORDER BY season DESC", Map.of(), String.class);
    }

    /** The match weeks of a season in order. */
    public List<Integer> weeks(String season) {
        return jdbc.queryForList("SELECT DISTINCT week FROM fixtures WHERE season = :season ORDER BY week",
                Map.of("season", season), Integer.class);
    }

    /**
     * "Current or next" match week: the week of the first SCHEDULED match from now on;
     * else the first week that still has a SCHEDULED match; else the last week. Null if the season has no fixtures.
     */
    public Integer currentOrNextWeek(String season, LocalDateTime now) {
        MapSqlParameterSource p = new MapSqlParameterSource("season", season).addValue("now", now);
        List<Integer> next = jdbc.queryForList("""
                SELECT week FROM fixtures WHERE season = :season AND status = 'SCHEDULED' AND match_date >= :now
                ORDER BY match_date, id LIMIT 1""", p, Integer.class);
        if (!next.isEmpty()) {
            return next.get(0);
        }
        Integer open = jdbc.queryForObject("SELECT MIN(week) FROM fixtures WHERE season = :season AND status = 'SCHEDULED'",
                p, Integer.class);
        if (open != null) {
            return open;
        }
        return jdbc.queryForObject("SELECT MAX(week) FROM fixtures WHERE season = :season", p, Integer.class);
    }

    /** The last match week with at least one PLAYED match, or null. */
    public Integer lastPlayedWeek(String season) {
        return jdbc.queryForObject("SELECT MAX(week) FROM fixtures WHERE season = :season AND status = 'PLAYED'",
                Map.of("season", season), Integer.class);
    }

    /**
     * League table numbers from v_standings, one row per club - clubs without a played match get zeros.
     * Positions and form are added by StandingsService (position 0 here).
     */
    public List<StandingRow> standingsUnsorted(String season) {
        return jdbc.query("""
                SELECT c.id, c.name, c.logo_url,
                       COALESCE(s.played, 0) AS played, COALESCE(s.won, 0) AS won, COALESCE(s.drawn, 0) AS drawn,
                       COALESCE(s.lost, 0) AS lost, COALESCE(s.goals_for, 0) AS gf, COALESCE(s.goals_against, 0) AS ga,
                       COALESCE(s.goal_difference, 0) AS gd, COALESCE(s.points, 0) AS points
                FROM clubs c
                LEFT JOIN v_standings s ON s.club_id = c.id AND s.season = :season
                """, Map.of("season", season), (rs, i) -> new StandingRow(0, rs.getInt("id"), rs.getString("name"),
                rs.getString("logo_url"), rs.getInt("played"), rs.getInt("won"), rs.getInt("drawn"), rs.getInt("lost"),
                rs.getInt("gf"), rs.getInt("ga"), rs.getInt("gd"), rs.getInt("points"), List.of()));
    }

    /** A result of one club in one match: goals for / against, newest first per club. */
    public record ClubScore(Integer clubId, int goalsFor, int goalsAgainst, LocalDateTime matchDate) {
    }

    /**
     * The last 5 played matches of EVERY club in a season (one query, MySQL window function).
     * Returned per club, newest first.
     */
    public Map<Integer, List<ClubScore>> lastFiveScores(String season) {
        List<ClubScore> rows = jdbc.query("""
                SELECT club_id, gf, ga, match_date FROM (
                    SELECT r.*, ROW_NUMBER() OVER (PARTITION BY r.club_id ORDER BY r.match_date DESC, r.fixture_id DESC) AS rn
                    FROM (
                        SELECT id AS fixture_id, home_club_id AS club_id, home_score AS gf, away_score AS ga, match_date
                        FROM fixtures WHERE season = :season AND status = 'PLAYED'
                        UNION ALL
                        SELECT id, away_club_id, away_score, home_score, match_date
                        FROM fixtures WHERE season = :season AND status = 'PLAYED'
                    ) r
                ) x
                WHERE x.rn <= 5
                ORDER BY club_id, match_date DESC
                """, Map.of("season", season), (rs, i) -> new ClubScore(rs.getInt("club_id"), rs.getInt("gf"),
                rs.getInt("ga"), rs.getObject("match_date", LocalDateTime.class)));
        Map<Integer, List<ClubScore>> byClub = new LinkedHashMap<>();
        for (ClubScore s : rows) {
            byClub.computeIfAbsent(s.clubId(), k -> new ArrayList<>()).add(s);
        }
        return byClub;
    }
}
