package et.epl.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Stage 17A: read-only academy figures for alerts, admin and government pages (counts only, never a youth name or
 * guardian data - except the alert about consent, which names the club and the session, not the child).
 */
@Repository
public class AcademyQueries {

    private final NamedParameterJdbcTemplate jdbc;

    public AcademyQueries(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    public record FraudOpen(int warningId, int clubId, String clubName, LocalDateTime createdAt) {
    }

    /** Age-fraud warnings nobody reviewed yet. */
    public List<FraudOpen> fraudOpen() {
        return jdbc.query("""
                SELECT w.id, w.club_id, c.name, w.created_at FROM academy_fraud_warnings w JOIN clubs c ON c.id = w.club_id
                WHERE w.reviewed_at IS NULL ORDER BY w.created_at
                """, new MapSqlParameterSource(),
                (rs, i) -> new FraudOpen(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getTimestamp(4).toLocalDateTime()));
    }

    public record ConsentMissing(int sessionId, int clubId, String clubName, String ageGroup, LocalDate sessionDate, long players) {
    }

    /** Sessions where a player under 18 (on the session date) without consent on that date was present. */
    public List<ConsentMissing> consentMissing() {
        return jdbc.query("""
                SELECT s.id, t.club_id, c.name, t.age_group, s.session_date, COUNT(*) AS n
                FROM academy_attendance a
                JOIN academy_sessions s ON s.id = a.session_id
                JOIN academy_teams t ON t.id = s.team_id
                JOIN clubs c ON c.id = t.club_id
                JOIN academy_players p ON p.id = a.academy_player_id
                WHERE a.present = TRUE AND TIMESTAMPDIFF(YEAR, p.date_of_birth, s.session_date) < 18
                  AND (p.consent_given = FALSE OR p.consent_date IS NULL OR p.consent_date > s.session_date)
                GROUP BY s.id, t.club_id, c.name, t.age_group, s.session_date
                ORDER BY s.session_date
                """, new MapSqlParameterSource(),
                (rs, i) -> new ConsentMissing(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getString(4),
                        rs.getDate(5).toLocalDate(), rs.getLong(6)));
    }

    public record IdleTeam(int teamId, int clubId, String clubName, String ageGroup, LocalDate lastSession) {
    }

    /** Teams of the season without a session since :since (lastSession null = never). */
    public List<IdleTeam> idleTeams(String season, LocalDate since) {
        return jdbc.query("""
                SELECT t.id, t.club_id, c.name, t.age_group, MAX(s.session_date) AS last_session
                FROM academy_teams t JOIN clubs c ON c.id = t.club_id
                LEFT JOIN academy_sessions s ON s.team_id = t.id
                WHERE t.season = :season
                GROUP BY t.id, t.club_id, c.name, t.age_group
                HAVING last_session IS NULL OR last_session < :since
                ORDER BY c.name, t.age_group
                """, new MapSqlParameterSource("season", season).addValue("since", since),
                (rs, i) -> new IdleTeam(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getString(4),
                        rs.getDate(5) == null ? null : rs.getDate(5).toLocalDate()));
    }

    public record ClubCounts(int clubId, String clubName, long teams, long u13, long u15, long u17, long u20, long minors,
                             long minorsWithoutConsent, long openFraud) {
    }

    /** Per club: teams of the season, ACTIVE youth players per age group, minors, minors without consent, open fraud warnings. */
    public List<ClubCounts> clubCounts(String season, LocalDate today) {
        return jdbc.query("""
                SELECT c.id, c.name,
                  (SELECT COUNT(*) FROM academy_teams t WHERE t.club_id = c.id AND t.season = :season) AS teams,
                  (SELECT COUNT(*) FROM academy_players p JOIN academy_teams t ON t.id = p.team_id
                     WHERE p.club_id = c.id AND p.status = 'ACTIVE' AND t.age_group = 'U13') AS u13,
                  (SELECT COUNT(*) FROM academy_players p JOIN academy_teams t ON t.id = p.team_id
                     WHERE p.club_id = c.id AND p.status = 'ACTIVE' AND t.age_group = 'U15') AS u15,
                  (SELECT COUNT(*) FROM academy_players p JOIN academy_teams t ON t.id = p.team_id
                     WHERE p.club_id = c.id AND p.status = 'ACTIVE' AND t.age_group = 'U17') AS u17,
                  (SELECT COUNT(*) FROM academy_players p JOIN academy_teams t ON t.id = p.team_id
                     WHERE p.club_id = c.id AND p.status = 'ACTIVE' AND t.age_group = 'U20') AS u20,
                  (SELECT COUNT(*) FROM academy_players p WHERE p.club_id = c.id AND p.status = 'ACTIVE'
                     AND TIMESTAMPDIFF(YEAR, p.date_of_birth, :today) < 18) AS minors,
                  (SELECT COUNT(*) FROM academy_players p WHERE p.club_id = c.id AND p.status = 'ACTIVE'
                     AND TIMESTAMPDIFF(YEAR, p.date_of_birth, :today) < 18 AND p.consent_given = FALSE) AS no_consent,
                  (SELECT COUNT(*) FROM academy_fraud_warnings w WHERE w.club_id = c.id AND w.reviewed_at IS NULL) AS fraud
                FROM clubs c ORDER BY c.name
                """, new MapSqlParameterSource("season", season).addValue("today", today),
                (rs, i) -> new ClubCounts(rs.getInt(1), rs.getString(2), rs.getLong(3), rs.getLong(4), rs.getLong(5),
                        rs.getLong(6), rs.getLong(7), rs.getLong(8), rs.getLong(9), rs.getLong(10)));
    }

    /** Players (professional) with the same name and a different date of birth: age-fraud check against the players table. */
    public List<String> professionalsSameNameOtherBirth(String first, String last, LocalDate dateOfBirth) {
        return jdbc.query("""
                SELECT CONCAT(COALESCE(c.name, 'no club'), ' (', p.date_of_birth, ')') FROM players p LEFT JOIN clubs c ON c.id = p.club_id
                WHERE LOWER(p.first_name) = LOWER(:first) AND LOWER(p.last_name) = LOWER(:last) AND p.date_of_birth <> :dob
                """, new MapSqlParameterSource("first", first).addValue("last", last).addValue("dob", dateOfBirth),
                (rs, i) -> rs.getString(1));
    }
}
