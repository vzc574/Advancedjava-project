package et.epl.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The rows of the downloadable reports, one club and one period (from inclusive, to exclusive).
 * Each method returns the table rows in the column order of ReportService.
 */
@Repository
public class ReportQueries {

    private final NamedParameterJdbcTemplate jdbc;

    public ReportQueries(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    private static MapSqlParameterSource params(Integer clubId, LocalDate from, LocalDate to) {
        return new MapSqlParameterSource("clubId", clubId).addValue("from", from).addValue("to", to);
    }

    private static List<Object> row(Object... values) {
        return new ArrayList<>(Arrays.asList(values));
    }

    /** Date, Source, Reference, Description, Recorded by, Amount (reversals negative). */
    public List<List<Object>> income(Integer clubId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT i.date, i.source, i.reference, i.description, u.full_name,
                       CASE WHEN i.is_reversal THEN -i.amount ELSE i.amount END AS amount
                FROM incomes i JOIN users u ON u.id = i.recorded_by
                WHERE i.club_id = :clubId AND i.date >= :from AND i.date < :to
                ORDER BY i.date, i.id
                """, params(clubId, from, to), (rs, n) -> row(rs.getObject("date", LocalDate.class), rs.getString("source"),
                rs.getString("reference"), rs.getString("description"), rs.getString("full_name"), rs.getBigDecimal("amount")));
    }

    /** Requested, Category, Description, Method, Status, Requested by, Approved by, Amount (APPROVED + PAID only). */
    public List<List<Object>> expenses(Integer clubId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT DATE(e.request_date) AS d, e.category, e.description, e.payment_method, e.status,
                       r.full_name AS requester, a.full_name AS approver, e.amount
                FROM expenses e JOIN users r ON r.id = e.requested_by LEFT JOIN users a ON a.id = e.approved_by
                WHERE e.club_id = :clubId AND e.status IN ('APPROVED','PAID')
                  AND e.request_date >= :from AND e.request_date < :to
                ORDER BY e.request_date, e.id
                """, params(clubId, from, to), (rs, n) -> row(rs.getObject("d", LocalDate.class), rs.getString("category"),
                rs.getString("description"), rs.getString("payment_method"), rs.getString("status"),
                rs.getString("requester"), rs.getString("approver"), rs.getBigDecimal("amount")));
    }

    /** Month, Player, Status, Method, Reference, Paid on, Due, Paid, Remaining (wage months in the period). */
    public List<List<Object>> wages(Integer clubId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT DATE_FORMAT(w.month, '%Y-%m') AS month, CONCAT(p.first_name, ' ', p.last_name) AS player,
                       w.status, w.payment_method, w.payment_reference, w.payment_date,
                       w.amount_due, w.amount_paid, w.amount_due - w.amount_paid AS remaining
                FROM wage_payments w JOIN contracts c ON c.id = w.contract_id JOIN players p ON p.id = c.player_id
                WHERE c.club_id = :clubId AND w.month >= :from AND w.month < :to
                ORDER BY w.month, p.last_name, p.first_name
                """, params(clubId, from, to), (rs, n) -> row(rs.getString("month"), rs.getString("player"),
                rs.getString("status"), rs.getString("payment_method"), rs.getString("payment_reference"),
                rs.getObject("payment_date", LocalDate.class), rs.getBigDecimal("amount_due"),
                rs.getBigDecimal("amount_paid"), rs.getBigDecimal("remaining")));
    }

    /** Sponsor, Type, Due date, Status, Received on, Reference, Amount, Received (club contracts, due in the period). */
    public List<List<Object>> commercial(Integer clubId, LocalDate from, LocalDate to, LocalDate today) {
        return jdbc.query("""
                SELECT sc.sponsor_name, sc.type, cp.due_date,
                       CASE WHEN cp.received_date IS NOT NULL THEN 'Received'
                            WHEN cp.is_cancelled THEN 'Cancelled'
                            WHEN cp.due_date < :today THEN 'OVERDUE' ELSE 'Expected' END AS state,
                       cp.received_date, cp.reference, cp.amount,
                       CASE WHEN cp.received_date IS NOT NULL THEN cp.amount ELSE 0 END AS received
                FROM commercial_payments cp JOIN sponsorship_contracts sc ON sc.id = cp.contract_id
                WHERE sc.club_id = :clubId AND cp.due_date >= :from AND cp.due_date < :to
                ORDER BY cp.due_date, sc.sponsor_name
                """, params(clubId, from, to).addValue("today", today), (rs, n) -> row(rs.getString("sponsor_name"),
                rs.getString("type"), rs.getObject("due_date", LocalDate.class), rs.getString("state"),
                rs.getObject("received_date", LocalDate.class), rs.getString("reference"), rs.getBigDecimal("amount"),
                rs.getBigDecimal("received")));
    }

    /** Helper for other report rows. */
    public static BigDecimal zeroIfNull(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
