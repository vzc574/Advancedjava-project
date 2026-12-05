package et.epl.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stage 16A, read-only rows for the referee and integrity alert rules. Never selects the reporter contact or the
 * description of an integrity report (the government sees the alert list).
 */
@Repository
public class RefereeQueries {

    private final NamedParameterJdbcTemplate jdbc;

    public RefereeQueries(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    /** How often one MAIN referee had one club in one season (active assignments, postponed matches not counted). */
    public record MainWithClub(int refereeId, String refereeName, int clubId, String clubName, String season, int matches) {
    }

    public List<MainWithClub> mainWithClub() {
        return jdbc.query("""
                SELECT r.id AS referee_id, u.full_name, c.id AS club_id, c.name AS club_name, f.season, COUNT(*) AS matches
                FROM referee_assignments a
                JOIN referees r ON r.id = a.referee_id
                JOIN users u ON u.id = r.user_id
                JOIN fixtures f ON f.id = a.fixture_id
                JOIN clubs c ON c.id IN (f.home_club_id, f.away_club_id)
                WHERE a.role = 'MAIN' AND a.status IN ('ASSIGNED','CONFIRMED') AND f.status <> 'POSTPONED'
                GROUP BY r.id, u.full_name, c.id, c.name, f.season
                """, new MapSqlParameterSource(), (rs, i) -> new MainWithClub(rs.getInt("referee_id"), rs.getString("full_name"),
                rs.getInt("club_id"), rs.getString("club_name"), rs.getString("season"), rs.getInt("matches")));
    }

    /**
     * Assignments made in the last hours before kick-off that REPLACED an earlier official of the same role
     * (a late change of a match official).
     */
    public record LateChange(int assignmentId, int fixtureId, String match, int homeClubId, String homeClubName,
                             LocalDateTime matchDate, String role, String refereeName, LocalDateTime assignedAt) {
    }

    public List<LateChange> lateChanges(int hours, LocalDateTime since) {
        return jdbc.query("""
                SELECT a.id, f.id AS fixture_id, CONCAT(h.name, ' - ', w.name) AS match_name, h.id AS home_id, h.name AS home_name,
                       f.match_date, a.role, u.full_name, a.assigned_at
                FROM referee_assignments a
                JOIN fixtures f ON f.id = a.fixture_id
                JOIN clubs h ON h.id = f.home_club_id
                JOIN clubs w ON w.id = f.away_club_id
                JOIN referees r ON r.id = a.referee_id
                JOIN users u ON u.id = r.user_id
                WHERE a.assigned_at > DATE_SUB(f.match_date, INTERVAL :hours HOUR)
                  AND f.match_date >= :since
                  AND EXISTS (SELECT 1 FROM referee_assignments b
                              WHERE b.fixture_id = a.fixture_id AND b.role = a.role AND b.id < a.id)
                """, new MapSqlParameterSource("hours", hours).addValue("since", since),
                (rs, i) -> new LateChange(rs.getInt("id"), rs.getInt("fixture_id"), rs.getString("match_name"),
                        rs.getInt("home_id"), rs.getString("home_name"), rs.getTimestamp("match_date").toLocalDateTime(),
                        rs.getString("role"), rs.getString("full_name"), rs.getTimestamp("assigned_at").toLocalDateTime()));
    }

    /** Integrity reports still RECEIVED (no action): id, category and date only. */
    public record WaitingIntegrity(int id, String category, LocalDateTime createdAt) {
    }

    public List<WaitingIntegrity> waitingIntegrity() {
        return jdbc.query("SELECT id, category, created_at FROM integrity_reports WHERE status = 'RECEIVED' ORDER BY created_at",
                new MapSqlParameterSource(), (rs, i) -> new WaitingIntegrity(rs.getInt("id"), rs.getString("category"),
                        rs.getTimestamp("created_at").toLocalDateTime()));
    }

    /** Active officials of PLAYED fixtures whose fee is not paid. */
    public record UnpaidFee(int assignmentId, int fixtureId, String match, int homeClubId, String homeClubName,
                            LocalDateTime matchDate, String role, String refereeName, BigDecimal fee) {
    }

    public List<UnpaidFee> unpaidFees() {
        return jdbc.query("""
                SELECT a.id, f.id AS fixture_id, CONCAT(h.name, ' - ', w.name) AS match_name, h.id AS home_id, h.name AS home_name,
                       f.match_date, a.role, u.full_name, a.fee
                FROM referee_assignments a
                JOIN fixtures f ON f.id = a.fixture_id
                JOIN clubs h ON h.id = f.home_club_id
                JOIN clubs w ON w.id = f.away_club_id
                JOIN referees r ON r.id = a.referee_id
                JOIN users u ON u.id = r.user_id
                WHERE a.status IN ('ASSIGNED','CONFIRMED') AND a.fee_paid = FALSE AND f.status = 'PLAYED'
                """, new MapSqlParameterSource(), (rs, i) -> new UnpaidFee(rs.getInt("id"), rs.getInt("fixture_id"),
                rs.getString("match_name"), rs.getInt("home_id"), rs.getString("home_name"),
                rs.getTimestamp("match_date").toLocalDateTime(), rs.getString("role"), rs.getString("full_name"),
                rs.getBigDecimal("fee")));
    }

    /** Declined officials of future fixtures not replaced yet. */
    public record OpenDecline(int fixtureId, String match, int homeClubId, String homeClubName, LocalDateTime matchDate,
                              String role, String refereeName) {
    }

    public List<OpenDecline> openDeclines(LocalDateTime now) {
        return jdbc.query("""
                SELECT DISTINCT f.id AS fixture_id, CONCAT(h.name, ' - ', w.name) AS match_name, h.id AS home_id,
                       h.name AS home_name, f.match_date, a.role, u.full_name
                FROM referee_assignments a
                JOIN fixtures f ON f.id = a.fixture_id
                JOIN clubs h ON h.id = f.home_club_id
                JOIN clubs w ON w.id = f.away_club_id
                JOIN referees r ON r.id = a.referee_id
                JOIN users u ON u.id = r.user_id
                WHERE a.status = 'DECLINED' AND f.match_date > :now AND f.status = 'SCHEDULED'
                  AND NOT EXISTS (SELECT 1 FROM referee_assignments b WHERE b.fixture_id = a.fixture_id AND b.role = a.role
                                  AND b.status IN ('ASSIGNED','CONFIRMED'))
                """, new MapSqlParameterSource("now", now), (rs, i) -> new OpenDecline(rs.getInt("fixture_id"),
                rs.getString("match_name"), rs.getInt("home_id"), rs.getString("home_name"),
                rs.getTimestamp("match_date").toLocalDateTime(), rs.getString("role"), rs.getString("full_name")));
    }

    /** A card in the comparison: player, YELLOW or RED (a second yellow on the sheet counts as YELLOW). */
    public record Card(int playerId, String playerName, String type) {
    }

    /** A PLAYED fixture with a referee report: scores and cards of both sides. */
    public record ReportVsSheet(int fixtureId, String match, int homeClubId, String homeClubName, LocalDateTime matchDate,
                                int sheetHome, int sheetAway, int reportHome, int reportAway,
                                List<Card> sheetCards, List<Card> reportCards) {
    }

    public List<ReportVsSheet> reportsVsSheets() {
        Map<Integer, ReportVsSheet> byFixture = new LinkedHashMap<>();
        jdbc.query("""
                SELECT f.id, CONCAT(h.name, ' - ', w.name) AS match_name, h.id AS home_id, h.name AS home_name, f.match_date,
                       f.home_score, f.away_score, m.home_score AS r_home, m.away_score AS r_away
                FROM match_reports m
                JOIN fixtures f ON f.id = m.fixture_id
                JOIN clubs h ON h.id = f.home_club_id
                JOIN clubs w ON w.id = f.away_club_id
                WHERE f.status = 'PLAYED' AND f.home_score IS NOT NULL
                """, new MapSqlParameterSource(), rs -> {
            int id = rs.getInt("id");
            byFixture.put(id, new ReportVsSheet(id, rs.getString("match_name"), rs.getInt("home_id"), rs.getString("home_name"),
                    rs.getTimestamp("match_date").toLocalDateTime(), rs.getInt("home_score"), rs.getInt("away_score"),
                    rs.getInt("r_home"), rs.getInt("r_away"), new ArrayList<>(), new ArrayList<>()));
        });
        if (byFixture.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource ids = new MapSqlParameterSource("ids", byFixture.keySet());
        jdbc.query("""
                SELECT d.fixture_id, d.player_id, CONCAT(p.first_name, ' ', p.last_name) AS name,
                       CASE WHEN d.card_type = 'RED' AND d.reason = 'Second yellow card' THEN 'YELLOW' ELSE d.card_type END AS t
                FROM discipline_records d JOIN players p ON p.id = d.player_id
                WHERE d.fixture_id IN (:ids) AND d.is_manual = FALSE AND d.card_type IS NOT NULL
                """, ids, rs -> {
            byFixture.get(rs.getInt("fixture_id")).sheetCards()
                    .add(new Card(rs.getInt("player_id"), rs.getString("name"), rs.getString("t")));
        });
        jdbc.query("""
                SELECT m.fixture_id, c.player_id, CONCAT(p.first_name, ' ', p.last_name) AS name, c.card_type
                FROM match_report_cards c JOIN match_reports m ON m.id = c.report_id JOIN players p ON p.id = c.player_id
                WHERE m.fixture_id IN (:ids)
                """, ids, rs -> {
            byFixture.get(rs.getInt("fixture_id")).reportCards()
                    .add(new Card(rs.getInt("player_id"), rs.getString("name"), rs.getString("card_type")));
        });
        return new ArrayList<>(byFixture.values());
    }

    /** The cards on the admin's match sheet of one fixture (second yellow = YELLOW). */
    public List<Card> sheetCards(int fixtureId) {
        return jdbc.query("""
                SELECT d.player_id, CONCAT(p.first_name, ' ', p.last_name) AS name,
                       CASE WHEN d.card_type = 'RED' AND d.reason = 'Second yellow card' THEN 'YELLOW' ELSE d.card_type END AS t
                FROM discipline_records d JOIN players p ON p.id = d.player_id
                WHERE d.fixture_id = :id AND d.is_manual = FALSE AND d.card_type IS NOT NULL
                ORDER BY d.minute
                """, new MapSqlParameterSource("id", fixtureId),
                (rs, i) -> new Card(rs.getInt("player_id"), rs.getString("name"), rs.getString("t")));
    }
}
