package et.epl.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Stage 15A, read-only ticket TOTALS for the alert rules, the public transparency page and the government club-finance
 * page. Never selects buyer names, phones or e-mails.
 */
@Repository
public class TicketQueries {

    private final NamedParameterJdbcTemplate jdbc;

    public TicketQueries(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    /**
     * Ticket totals of one fixture: paid orders and seats, scanned tickets, the settlement (if any) and the TICKETS income
     * recorded for it (reference TKT-FX-{id}, reversals subtracted).
     */
    public record FixtureTickets(int fixtureId, int clubId, String clubName, String match, LocalDateTime matchDate,
                                 String status, BigDecimal paidTotal, long paidSeats, long scanned, boolean settled,
                                 BigDecimal settledGross, BigDecimal stadiumShare, BigDecimal netAmount,
                                 BigDecimal ticketIncome) {
    }

    /** Fixtures with ticket categories; clubId / season null = all. */
    public List<FixtureTickets> fixtures(Integer clubId, String season) {
        MapSqlParameterSource p = new MapSqlParameterSource("clubId", clubId).addValue("season", season);
        return jdbc.query("""
                SELECT f.id, f.home_club_id, hc.name AS club_name, CONCAT(hc.name, ' - ', ac.name) AS match_name,
                       f.match_date, f.status,
                       COALESCE((SELECT SUM(o.total) FROM ticket_orders o WHERE o.fixture_id = f.id AND o.status = 'PAID'), 0) AS paid_total,
                       COALESCE((SELECT SUM(o.quantity) FROM ticket_orders o WHERE o.fixture_id = f.id AND o.status = 'PAID'), 0) AS paid_seats,
                       (SELECT COUNT(*) FROM tickets t JOIN ticket_orders o ON o.id = t.order_id
                         WHERE o.fixture_id = f.id AND t.status = 'USED') AS scanned,
                       s.id AS settlement_id, s.gross_amount, s.stadium_share, s.net_amount,
                       COALESCE((SELECT SUM(CASE WHEN i.is_reversal THEN -i.amount ELSE i.amount END) FROM incomes i
                                  WHERE i.club_id = f.home_club_id AND i.source = 'TICKETS'
                                    AND (i.reference = CONCAT('TKT-FX-', f.id)
                                         OR i.reverses_income_id IN (SELECT i2.id FROM incomes i2
                                                                     WHERE i2.reference = CONCAT('TKT-FX-', f.id)))), 0) AS ticket_income
                FROM fixtures f
                JOIN clubs hc ON hc.id = f.home_club_id
                JOIN clubs ac ON ac.id = f.away_club_id
                LEFT JOIN ticket_settlements s ON s.fixture_id = f.id
                WHERE EXISTS (SELECT 1 FROM ticket_categories c WHERE c.fixture_id = f.id)
                  AND (:clubId IS NULL OR f.home_club_id = :clubId)
                  AND (:season IS NULL OR f.season = :season)
                ORDER BY f.match_date DESC
                """, p, (rs, i) -> new FixtureTickets(rs.getInt("id"), rs.getInt("home_club_id"), rs.getString("club_name"),
                rs.getString("match_name"), rs.getTimestamp("match_date").toLocalDateTime(), rs.getString("status"),
                money(rs.getBigDecimal("paid_total")), rs.getLong("paid_seats"), rs.getLong("scanned"),
                rs.getObject("settlement_id") != null, rs.getBigDecimal("gross_amount"), rs.getBigDecimal("stadium_share"),
                rs.getBigDecimal("net_amount"), money(rs.getBigDecimal("ticket_income"))));
    }

    /** One manual payment confirmation (who, when) - for the alert on many confirmations in a short time. */
    public record Confirmation(int userId, String userName, Integer clubId, String clubName, LocalDateTime at) {
    }

    public List<Confirmation> manualConfirmations(LocalDate since) {
        return jdbc.query("""
                SELECT o.confirmed_by, u.full_name, f.home_club_id, c.name AS club_name, o.paid_at
                FROM ticket_orders o
                JOIN users u ON u.id = o.confirmed_by
                JOIN fixtures f ON f.id = o.fixture_id
                JOIN clubs c ON c.id = f.home_club_id
                WHERE o.confirmed_by IS NOT NULL AND o.paid_at >= :since
                ORDER BY o.confirmed_by, o.paid_at
                """, new MapSqlParameterSource("since", Timestamp.valueOf(since.atStartOfDay())),
                (rs, i) -> new Confirmation(rs.getInt("confirmed_by"), rs.getString("full_name"), rs.getInt("home_club_id"),
                        rs.getString("club_name"), rs.getTimestamp("paid_at").toLocalDateTime()));
    }

    private static BigDecimal money(BigDecimal b) {
        return b == null ? BigDecimal.ZERO : b;
    }
}
