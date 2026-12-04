package et.epl.repository;

import et.epl.dto.players.PlayerStatRows.AwardLine;
import et.epl.dto.players.PlayerStatRows.CardRow;
import et.epl.dto.players.PlayerStatRows.CareerLine;
import et.epl.dto.players.PlayerStatRows.CareerTotals;
import et.epl.dto.players.PlayerStatRows.ClubSpell;
import et.epl.dto.players.PlayerStatRows.FormPoint;
import et.epl.dto.players.PlayerStatRows.HubRow;
import et.epl.dto.players.PlayerStatRows.MatchLine;
import et.epl.dto.players.PlayerStatRows.MonthTotal;
import et.epl.dto.players.PlayerStatRows.ProfileExtra;
import et.epl.dto.players.PlayerStatRows.SeasonLine;
import et.epl.dto.players.PlayerStatRows.SeasonTotal;
import et.epl.dto.players.PlayerStatRows.TransferLine;
import et.epl.dto.players.PlayerStatRows.TrophyWin;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Read-only SQL of the player pages, the statistics hub, trophies and award suggestions (Stage 13).
 * Every total and average is calculated by MySQL (views v_player_form, v_player_season_stats, v_player_career_stats
 * or GROUP BY), so no list of matches is ever loaded to add it up in Java.
 *
 * PRIVACY: the queries select only public football data. Date of birth is used only inside SQL to calculate the
 * age; wages, contracts, national id, complaints, per diems, injury description, transfer fees and agents are
 * never selected.
 */
@Repository
public class PlayerStatsQueries {

    /** Who has a public profile: registered and playing for a licensed (or licence pending) club. */
    public static final String PUBLIC_PLAYER = "p.status IN ('ACTIVE','INJURED','SUSPENDED') "
            + "AND p.club_id IS NOT NULL AND c.licence_status IN ('LICENSED','PENDING')";

    private final NamedParameterJdbcTemplate jdbc;

    public PlayerStatsQueries(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    // ===================================================================== cards (list, profile header, club squad)

    private static final String CARD_SELECT = """
            SELECT p.id, p.first_name, p.last_name, p.position, p.shirt_number, p.nationality, p.photo_url, p.status,
                   TIMESTAMPDIFF(YEAR, p.date_of_birth, CURDATE()) AS age,
                   c.id AS club_id, c.name AS club_name, c.logo_url AS club_logo,
                   COALESCE(ss.apps, 0) AS apps, COALESCE(ss.goals, 0) AS goals, COALESCE(ss.assists, 0) AS assists,
                   COALESCE(ss.clean_sheets, 0) AS clean_sheets, COALESCE(ss.saves, 0) AS saves, ss.avg_rating AS season_avg,
                   vf.form_rating, cs.career_avg, COALESCE(cs.rated, 0) AS rated
            FROM players p
            JOIN clubs c ON c.id = p.club_id
            LEFT JOIN (SELECT s.player_id, SUM(s.minutes_played > 0) AS apps, SUM(s.goals) AS goals,
                              SUM(s.assists) AS assists, SUM(s.clean_sheet) AS clean_sheets, SUM(s.saves) AS saves,
                              AVG(COALESCE(s.adjusted_rating, s.calculated_rating)) AS avg_rating
                       FROM player_match_stats s JOIN fixtures f ON f.id = s.fixture_id
                       WHERE f.season = :season GROUP BY s.player_id) ss ON ss.player_id = p.id
            LEFT JOIN v_player_form vf ON vf.id = p.id
            LEFT JOIN (SELECT s.player_id, AVG(COALESCE(s.adjusted_rating, s.calculated_rating)) AS career_avg,
                              COUNT(COALESCE(s.adjusted_rating, s.calculated_rating)) AS rated
                       FROM player_match_stats s GROUP BY s.player_id) cs ON cs.player_id = p.id
            """;

    private static final RowMapper<CardRow> CARD = (rs, n) -> new CardRow(rs.getInt("id"), rs.getString("first_name"),
            rs.getString("last_name"), rs.getString("position"), integer(rs, "shirt_number"),
            rs.getString("nationality"), rs.getString("photo_url"), rs.getString("status"), rs.getInt("age"),
            rs.getInt("club_id"), rs.getString("club_name"), rs.getString("club_logo"), rs.getLong("apps"),
            rs.getLong("goals"), rs.getLong("assists"), rs.getLong("clean_sheets"), rs.getLong("saves"),
            dec(rs, "season_avg"), dec(rs, "form_rating"), dec(rs, "career_avg"), rs.getLong("rated"));

    /** Every public player with this season's totals (one query; the list page filters and sorts in memory). */
    public List<CardRow> publicCards(String season) {
        return jdbc.query(CARD_SELECT + " WHERE " + PUBLIC_PLAYER + " ORDER BY p.last_name, p.first_name, p.id",
                Map.of("season", season), CARD);
    }

    /** One public player, or empty (unknown, pending, rejected, released or at an unlicensed club). */
    public Optional<CardRow> publicCard(int playerId, String season) {
        return jdbc.query(CARD_SELECT + " WHERE p.id = :id AND " + PUBLIC_PLAYER,
                new MapSqlParameterSource("season", season).addValue("id", playerId), CARD).stream().findFirst();
    }

    /** The rating averages of any player (also not public ones, e.g. for the own dashboard of a pending player). */
    public Optional<CardRow> anyCard(int playerId, String season) {
        return jdbc.query(CARD_SELECT + " WHERE p.id = :id",
                new MapSqlParameterSource("season", season).addValue("id", playerId), CARD).stream().findFirst();
    }

    public ProfileExtra profileExtra(int playerId) {
        return jdbc.queryForObject("SELECT height_cm, weight_kg, preferred_foot, bio FROM players WHERE id = :id",
                Map.of("id", playerId), (rs, n) -> new ProfileExtra(integer(rs, "height_cm"),
                        integer(rs, "weight_kg"), rs.getString("preferred_foot"), rs.getString("bio")));
    }

    // ===================================================================== profile tabs

    public SeasonLine seasonLine(int playerId, String season) {
        return jdbc.queryForObject("""
                SELECT COUNT(s.id) AS n, COALESCE(SUM(s.minutes_played > 0), 0) AS apps, COALESCE(SUM(s.started), 0) AS starts,
                       COALESCE(SUM(s.minutes_played), 0) AS minutes, COALESCE(SUM(s.goals), 0) AS goals,
                       COALESCE(SUM(s.assists), 0) AS assists, COALESCE(SUM(s.yellow_cards), 0) AS yellows,
                       COALESCE(SUM(s.red_card), 0) AS reds, COALESCE(SUM(s.clean_sheet), 0) AS clean_sheets,
                       COALESCE(SUM(s.saves), 0) AS saves, AVG(COALESCE(s.adjusted_rating, s.calculated_rating)) AS avg_rating
                FROM player_match_stats s JOIN fixtures f ON f.id = s.fixture_id
                WHERE s.player_id = :id AND f.season = :season
                """, new MapSqlParameterSource("id", playerId).addValue("season", season), (rs, n) -> new SeasonLine(
                rs.getLong("apps"), rs.getLong("starts"), rs.getLong("minutes"), rs.getLong("goals"), rs.getLong("assists"),
                rs.getLong("yellows"), rs.getLong("reds"), rs.getLong("clean_sheets"), rs.getLong("saves"),
                dec(rs, "avg_rating")));
    }

    /** The last 10 rated matches, newest first. */
    public List<FormPoint> form(int playerId) {
        return jdbc.query("""
                SELECT f.id, f.match_date, CASE WHEN s.club_id = f.home_club_id THEN ac.name ELSE hc.name END AS opponent,
                       COALESCE(s.adjusted_rating, s.calculated_rating) AS rating
                FROM player_match_stats s
                JOIN fixtures f ON f.id = s.fixture_id
                JOIN clubs hc ON hc.id = f.home_club_id
                JOIN clubs ac ON ac.id = f.away_club_id
                WHERE s.player_id = :id AND COALESCE(s.adjusted_rating, s.calculated_rating) IS NOT NULL
                ORDER BY f.match_date DESC, f.id DESC
                LIMIT 10
                """, Map.of("id", playerId), (rs, n) -> new FormPoint(rs.getInt("id"),
                rs.getTimestamp("match_date").toLocalDateTime(), rs.getString("opponent"), dec(rs, "rating")));
    }

    public List<MatchLine> matchLog(int playerId, String season) {
        return jdbc.query("""
                SELECT f.id, f.match_date, (s.club_id = f.home_club_id) AS home,
                       CASE WHEN s.club_id = f.home_club_id THEN f.away_club_id ELSE f.home_club_id END AS opponent_id,
                       CASE WHEN s.club_id = f.home_club_id THEN ac.name ELSE hc.name END AS opponent,
                       CASE WHEN s.club_id = f.home_club_id THEN f.home_score ELSE f.away_score END AS goals_for,
                       CASE WHEN s.club_id = f.home_club_id THEN f.away_score ELSE f.home_score END AS goals_against,
                       s.minutes_played, s.goals, s.assists, s.yellow_cards, s.red_card, s.calculated_rating, s.adjusted_rating
                FROM player_match_stats s
                JOIN fixtures f ON f.id = s.fixture_id
                JOIN clubs hc ON hc.id = f.home_club_id
                JOIN clubs ac ON ac.id = f.away_club_id
                WHERE s.player_id = :id AND f.season = :season
                ORDER BY f.match_date, f.id
                """, new MapSqlParameterSource("id", playerId).addValue("season", season), (rs, n) -> new MatchLine(
                rs.getInt("id"), rs.getTimestamp("match_date").toLocalDateTime(), rs.getString("opponent"),
                rs.getInt("opponent_id"), rs.getBoolean("home"), integer(rs, "goals_for"), integer(rs, "goals_against"), rs.getInt("minutes_played"), rs.getInt("goals"),
                rs.getInt("assists"), rs.getInt("yellow_cards"), rs.getBoolean("red_card"),
                dec(rs, "calculated_rating"), dec(rs, "adjusted_rating")));
    }

    /** Seasons in which the player has match statistics, newest first. */
    public List<String> seasonsOf(int playerId) {
        return jdbc.queryForList("""
                SELECT DISTINCT f.season FROM player_match_stats s JOIN fixtures f ON f.id = s.fixture_id
                WHERE s.player_id = :id ORDER BY f.season DESC
                """, Map.of("id", playerId), String.class);
    }

    public List<CareerLine> careerBySeason(int playerId) {
        return jdbc.query("""
                SELECT season, club_id, club_name, appearances, starts, minutes, goals, assists, yellow_cards, red_cards,
                       clean_sheets, average_rating
                FROM v_player_season_stats WHERE player_id = :id ORDER BY season DESC, club_name
                """, Map.of("id", playerId), (rs, n) -> new CareerLine(rs.getString("season"), rs.getInt("club_id"),
                rs.getString("club_name"), rs.getLong("appearances"), rs.getLong("starts"), rs.getLong("minutes"),
                rs.getLong("goals"), rs.getLong("assists"), rs.getLong("yellow_cards"), rs.getLong("red_cards"),
                rs.getLong("clean_sheets"), dec(rs, "average_rating")));
    }

    public CareerTotals careerTotals(int playerId) {
        return jdbc.query("""
                SELECT seasons, clubs, appearances, minutes, goals, assists, yellow_cards, red_cards, clean_sheets,
                       average_rating
                FROM v_player_career_stats WHERE id = :id
                """, Map.of("id", playerId), (rs, n) -> new CareerTotals(rs.getLong("seasons"), rs.getLong("clubs"),
                rs.getLong("appearances"), rs.getLong("minutes"), rs.getLong("goals"), rs.getLong("assists"),
                rs.getLong("yellow_cards"), rs.getLong("red_cards"), rs.getLong("clean_sheets"),
                dec(rs, "average_rating"))).stream().findFirst().orElse(CareerTotals.empty());
    }

    public List<ClubSpell> spells(int playerId) {
        return jdbc.query("""
                SELECT h.club_id, c.name, h.from_date, h.to_date
                FROM player_club_history h JOIN clubs c ON c.id = h.club_id
                WHERE h.player_id = :id ORDER BY h.from_date DESC
                """, Map.of("id", playerId), (rs, n) -> new ClubSpell(rs.getInt("club_id"), rs.getString("name"),
                date(rs, "from_date"), date(rs, "to_date")));
    }

    /** Approved transfers: date and clubs only (NO fee, NO agent). */
    public List<TransferLine> transfers(int playerId) {
        return jdbc.query("""
                SELECT t.transfer_date, t.from_club_id, fc.name AS from_club, t.to_club_id, tc.name AS to_club
                FROM transfers t
                LEFT JOIN clubs fc ON fc.id = t.from_club_id
                JOIN clubs tc ON tc.id = t.to_club_id
                WHERE t.player_id = :id AND t.status = 'APPROVED'
                ORDER BY t.transfer_date DESC
                """, Map.of("id", playerId), (rs, n) -> new TransferLine(date(rs, "transfer_date"),
                integer(rs, "from_club_id"), rs.getString("from_club"), rs.getInt("to_club_id"),
                rs.getString("to_club")));
    }

    // ===================================================================== awards and trophies

    private static final String AWARD_SELECT = """
            SELECT a.id, a.player_id, CONCAT(p.first_name, ' ', p.last_name) AS player_name, a.award, a.season, a.month,
                   a.club_id, c.name AS club_name,
                   (p.status IN ('ACTIVE','INJURED','SUSPENDED') AND pc.licence_status IN ('LICENSED','PENDING')) AS public_profile
            FROM player_awards a
            JOIN players p ON p.id = a.player_id
            JOIN clubs c ON c.id = a.club_id
            LEFT JOIN clubs pc ON pc.id = p.club_id
            """;

    private static final RowMapper<AwardLine> AWARD = (rs, n) -> new AwardLine(rs.getInt("id"), rs.getInt("player_id"),
            rs.getString("player_name"), rs.getString("award"), rs.getString("season"), integer(rs, "month"),
            rs.getInt("club_id"), rs.getString("club_name"), rs.getBoolean("public_profile"));

    public List<AwardLine> awardsOf(int playerId) {
        return jdbc.query(AWARD_SELECT + " WHERE a.player_id = :id ORDER BY a.season DESC, a.month DESC, a.award",
                Map.of("id", playerId), AWARD);
    }

    public List<AwardLine> allAwards() {
        return jdbc.query(AWARD_SELECT + " ORDER BY a.season DESC, a.award, a.month DESC, player_name", Map.of(), AWARD);
    }

    private static final String TROPHY_SELECT = """
            SELECT ct.id, t.id AS trophy_id, t.name AS trophy_name, t.type AS trophy_type, ct.season, c.id AS club_id,
                   c.name AS club_name, c.logo_url AS club_logo
            FROM club_trophies ct JOIN trophies t ON t.id = ct.trophy_id JOIN clubs c ON c.id = ct.club_id
            """;

    private static final RowMapper<TrophyWin> TROPHY = (rs, n) -> new TrophyWin(rs.getInt("id"), rs.getInt("trophy_id"),
            rs.getString("trophy_name"), rs.getString("trophy_type"), rs.getString("season"), rs.getInt("club_id"),
            rs.getString("club_name"), rs.getString("club_logo"));

    public List<TrophyWin> allTrophyWins() {
        return jdbc.query(TROPHY_SELECT + " ORDER BY t.name, ct.season DESC", Map.of(), TROPHY);
    }

    public List<TrophyWin> clubTrophyWins(int clubId) {
        return jdbc.query(TROPHY_SELECT + " WHERE ct.club_id = :id ORDER BY t.name, ct.season DESC", Map.of("id", clubId), TROPHY);
    }

    /**
     * Club trophies won while the player was at that club: the season (July 1st of its first year to June 30th of
     * the next) overlaps a spell in player_club_history.
     */
    public List<TrophyWin> trophiesWhileAtClub(int playerId) {
        return jdbc.query(TROPHY_SELECT + """
                 WHERE EXISTS (SELECT 1 FROM player_club_history h
                               WHERE h.player_id = :id AND h.club_id = ct.club_id
                                 AND h.from_date <= CONCAT(CAST(LEFT(ct.season, 4) AS UNSIGNED) + 1, '-06-30')
                                 AND (h.to_date IS NULL OR h.to_date >= CONCAT(LEFT(ct.season, 4), '-07-01')))
                 ORDER BY ct.season DESC, t.name
                """, Map.of("id", playerId), TROPHY);
    }

    // ===================================================================== statistics hub

    public List<HubRow> hubRows(String season) {
        return jdbc.query("""
                SELECT v.player_id, v.player_name, p.position, v.club_id, v.club_name, vc.logo_url, v.appearances, v.minutes,
                       v.goals, v.assists, v.yellow_cards, v.red_cards, v.clean_sheets, v.average_rating,
                       (p.status IN ('ACTIVE','INJURED','SUSPENDED') AND c.licence_status IN ('LICENSED','PENDING')) AS public_profile
                FROM v_player_season_stats v
                JOIN players p ON p.id = v.player_id
                JOIN clubs vc ON vc.id = v.club_id
                LEFT JOIN clubs c ON c.id = p.club_id
                WHERE v.season = :season
                """, Map.of("season", season), (rs, n) -> new HubRow(rs.getInt("player_id"), rs.getString("player_name"),
                rs.getString("position"), rs.getInt("club_id"), rs.getString("club_name"), rs.getString("logo_url"),
                rs.getLong("appearances"), rs.getLong("minutes"), rs.getLong("goals"), rs.getLong("assists"),
                rs.getLong("yellow_cards"), rs.getLong("red_cards"), rs.getLong("clean_sheets"),
                dec(rs, "average_rating"), rs.getBoolean("public_profile")));
    }

    /** Seasons that have fixtures, newest first. */
    public List<String> seasons() {
        return jdbc.queryForList("SELECT DISTINCT season FROM fixtures ORDER BY season DESC", Map.of(), String.class);
    }

    // ===================================================================== award suggestions

    /** One row per player over all clubs of the season; the club is the one of the player's last match. */
    public List<SeasonTotal> seasonTotals(String season, LocalDate seasonStart) {
        return jdbc.query("""
                SELECT t.*, lc.id AS club_id, lc.name AS club_name
                FROM (SELECT s.player_id, CONCAT(p.first_name, ' ', p.last_name) AS player_name, p.position,
                             TIMESTAMPDIFF(YEAR, p.date_of_birth, :start) AS age,
                             SUM(s.minutes_played > 0) AS apps, SUM(s.minutes_played) AS minutes, SUM(s.goals) AS goals,
                             SUM(s.clean_sheet) AS clean_sheets,
                             AVG(COALESCE(s.adjusted_rating, s.calculated_rating)) AS avg_rating,
                             (SELECT s2.club_id FROM player_match_stats s2 JOIN fixtures f2 ON f2.id = s2.fixture_id
                              WHERE s2.player_id = s.player_id AND f2.season = :season
                              ORDER BY f2.match_date DESC, f2.id DESC LIMIT 1) AS last_club
                      FROM player_match_stats s
                      JOIN fixtures f ON f.id = s.fixture_id
                      JOIN players p ON p.id = s.player_id
                      WHERE f.season = :season
                      GROUP BY s.player_id, player_name, p.position, age) t
                JOIN clubs lc ON lc.id = t.last_club
                """, new MapSqlParameterSource("season", season).addValue("start", Date.valueOf(seasonStart)),
                (rs, n) -> new SeasonTotal(rs.getInt("player_id"), rs.getString("player_name"), rs.getString("position"),
                        rs.getInt("age"), rs.getInt("club_id"), rs.getString("club_name"), rs.getLong("apps"),
                        rs.getLong("minutes"), rs.getLong("goals"), rs.getLong("clean_sheets"), dec(rs, "avg_rating")));
    }

    /** Rated matches per player in one calendar month of the season. */
    public List<MonthTotal> monthTotals(String season, int year, int month) {
        return jdbc.query("""
                SELECT s.player_id, CONCAT(p.first_name, ' ', p.last_name) AS player_name,
                       MAX(s.club_id) AS club_id, MAX(c.name) AS club_name,
                       COUNT(COALESCE(s.adjusted_rating, s.calculated_rating)) AS matches,
                       AVG(COALESCE(s.adjusted_rating, s.calculated_rating)) AS avg_rating
                FROM player_match_stats s
                JOIN fixtures f ON f.id = s.fixture_id
                JOIN players p ON p.id = s.player_id
                JOIN clubs c ON c.id = s.club_id
                WHERE f.season = :season AND YEAR(f.match_date) = :year AND MONTH(f.match_date) = :month
                GROUP BY s.player_id, player_name
                """, new MapSqlParameterSource("season", season).addValue("year", year).addValue("month", month),
                (rs, n) -> new MonthTotal(rs.getInt("player_id"), rs.getString("player_name"), rs.getInt("club_id"),
                        rs.getString("club_name"), rs.getLong("matches"), dec(rs, "avg_rating")));
    }

    /** The rating averages (form, that season, career) of every player who played in the season. */
    public List<CardRow> ratingInputsOfSeason(String season) {
        return jdbc.query(CARD_SELECT.replace("JOIN clubs c ON c.id = p.club_id", "LEFT JOIN clubs c ON c.id = p.club_id")
                        + " WHERE ss.player_id IS NOT NULL",
                Map.of("season", season), CARD);
    }

    /** [all fixtures, played fixtures] of a season (champion suggestion). */
    public long[] fixtureCounts(String season) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS total, COALESCE(SUM(status = 'PLAYED'), 0) AS played FROM fixtures WHERE season = :season
                """, Map.of("season", season), (rs, n) -> new long[]{rs.getLong("total"), rs.getLong("played")});
    }

    // ===================================================================== helpers

    private static BigDecimal dec(ResultSet rs, String column) throws SQLException {
        BigDecimal v = rs.getBigDecimal(column);
        return v == null ? null : v.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /** An INT or BIGINT column (MySQL types CASE results as BIGINT), null stays null. */
    private static Integer integer(ResultSet rs, String column) throws SQLException {
        Object v = rs.getObject(column);
        return v == null ? null : ((Number) v).intValue();
    }

    private static LocalDate date(ResultSet rs, String column) throws SQLException {
        Date d = rs.getDate(column);
        return d == null ? null : d.toLocalDate();
    }

}
