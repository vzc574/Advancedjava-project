package et.epl.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Read-only SQL for Stage 11: licence checks, the government club-finance page, the funding reconciliation and the
 * data of the government alert rules. A clubId parameter of null means "all clubs".
 * National IDs are never selected.
 */
@Repository
public class OversightQueries {

    private final NamedParameterJdbcTemplate jdbc;

    public OversightQueries(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    private static MapSqlParameterSource club(Integer clubId) {
        return new MapSqlParameterSource("clubId", clubId);
    }

    private static LocalDateTime time(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toLocalDateTime();
    }

    private static BigDecimal money(ResultSet rs, String column) throws SQLException {
        BigDecimal v = rs.getBigDecimal(column);
        return v == null ? BigDecimal.ZERO : v;
    }

    // ===================================================================== licence checks

    /** Players of the club (ACTIVE / INJURED / SUSPENDED) with an ACTIVE contract at this club. */
    public long playersWithActiveContract(Integer clubId) {
        Long n = jdbc.queryForObject("""
                SELECT COUNT(DISTINCT p.id) FROM players p
                JOIN contracts c ON c.player_id = p.id AND c.status = 'ACTIVE' AND c.club_id = p.club_id
                WHERE p.club_id = :clubId AND p.status IN ('ACTIVE', 'INJURED', 'SUSPENDED')
                """, club(clubId), Long.class);
        return n == null ? 0 : n;
    }

    public long playersUnpaid(Integer clubId, int minMonths) {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM v_unpaid_wages WHERE club_id = :clubId AND months_unpaid >= :m",
                club(clubId).addValue("m", minMonths), Long.class);
        return n == null ? 0 : n;
    }

    /** Budget categories of the season with a planned amount above 0. */
    public List<String> budgetCategoriesPlanned(Integer clubId, String season) {
        return jdbc.queryForList("SELECT category FROM budgets WHERE club_id = :clubId AND season = :season AND planned_amount > 0",
                club(clubId).addValue("season", season), String.class);
    }

    /** Complaints of the club's players not RESOLVED and created before the given time. */
    public long openComplaintsOlderThan(Integer clubId, LocalDateTime before) {
        Long n = jdbc.queryForObject("""
                SELECT COUNT(*) FROM complaints c JOIN players p ON p.id = c.player_id
                WHERE p.club_id = :clubId AND c.status <> 'RESOLVED' AND c.created_at < :before
                """, club(clubId).addValue("before", before), Long.class);
        return n == null ? 0 : n;
    }

    // ===================================================================== funding reconciliation

    /** Government funding recorded by the government vs GOVERNMENT income recorded by the club (reversals subtracted). */
    public record Reconciliation(int clubId, String clubName, BigDecimal governmentTotal, BigDecimal clubIncome) {
        public BigDecimal difference() {
            return governmentTotal.subtract(clubIncome);
        }

        public boolean mismatch() {
            return difference().signum() != 0;
        }
    }

    public List<Reconciliation> reconciliation(Integer clubId) {
        return jdbc.query("""
                SELECT c.id, c.name,
                       COALESCE((SELECT SUM(g.amount) FROM government_funding g WHERE g.club_id = c.id), 0) AS gov,
                       COALESCE((SELECT SUM(CASE WHEN i.is_reversal THEN -i.amount ELSE i.amount END) FROM incomes i
                                 WHERE i.club_id = c.id AND i.source = 'GOVERNMENT'), 0) AS income
                FROM clubs c WHERE (:clubId IS NULL OR c.id = :clubId) ORDER BY c.name
                """, club(clubId), (rs, i) -> new Reconciliation(rs.getInt("id"), rs.getString("name"),
                money(rs, "gov"), money(rs, "income")));
    }

    // ===================================================================== alert data and the finance page

    public record UnpaidRow(int playerId, String playerName, int clubId, String clubName, BigDecimal amountOwed,
                            int monthsUnpaid, LocalDate oldestMonth) {
    }

    public List<UnpaidRow> unpaidPlayers(Integer clubId, int minMonths) {
        return jdbc.query("""
                SELECT v.player_id, v.player_name, v.club_id, c.name AS club_name, v.amount_owed, v.months_unpaid,
                       (SELECT MIN(w.month) FROM wage_payments w JOIN contracts ct ON ct.id = w.contract_id
                        WHERE ct.player_id = v.player_id AND ct.club_id = v.club_id AND w.amount_paid < w.amount_due) AS oldest
                FROM v_unpaid_wages v JOIN clubs c ON c.id = v.club_id
                WHERE v.months_unpaid >= :m AND (:clubId IS NULL OR v.club_id = :clubId)
                ORDER BY c.name, v.months_unpaid DESC, v.player_name
                """, club(clubId).addValue("m", minMonths), (rs, i) -> new UnpaidRow(rs.getInt("player_id"),
                rs.getString("player_name"), rs.getInt("club_id"), rs.getString("club_name"), money(rs, "amount_owed"),
                rs.getInt("months_unpaid"), rs.getObject("oldest", LocalDate.class)));
    }

    public record ExpenseRow(int id, int clubId, String clubName, String category, String description, BigDecimal amount,
                             String paymentMethod, boolean hasReceipt, int requestedBy, String requesterName,
                             Integer approvedBy, String approverName, String status, LocalDateTime requestDate,
                             LocalDateTime decisionDate, Integer tripId, String receiptUrl) {
    }

    /** Expenses that are not REJECTED, requested on or after 'from'. */
    public List<ExpenseRow> expenses(Integer clubId, LocalDate from) {
        return jdbc.query("""
                SELECT e.id, e.club_id, c.name AS club_name, e.category, e.description, e.amount, e.payment_method,
                       e.receipt_url, e.receipt_no, e.requested_by, ru.full_name AS requester, e.approved_by,
                       au.full_name AS approver, e.status, e.request_date, e.decision_date, e.trip_id
                FROM expenses e JOIN clubs c ON c.id = e.club_id JOIN users ru ON ru.id = e.requested_by
                LEFT JOIN users au ON au.id = e.approved_by
                WHERE e.status <> 'REJECTED' AND e.request_date >= :from AND (:clubId IS NULL OR e.club_id = :clubId)
                ORDER BY e.request_date DESC, e.id DESC
                """, club(clubId).addValue("from", from.atStartOfDay()), (rs, i) -> new ExpenseRow(rs.getInt("id"),
                rs.getInt("club_id"), rs.getString("club_name"), rs.getString("category"), rs.getString("description"),
                money(rs, "amount"), rs.getString("payment_method"),
                rs.getString("receipt_url") != null || rs.getString("receipt_no") != null,
                rs.getInt("requested_by"), rs.getString("requester"), (Integer) rs.getObject("approved_by", Integer.class),
                rs.getString("approver"), rs.getString("status"), time(rs, "request_date"), time(rs, "decision_date"),
                rs.getObject("trip_id", Integer.class), rs.getString("receipt_url")));
    }

    public record TripRow(int id, int clubId, String clubName, String destination, LocalDate departureDate,
                          BigDecimal plannedTotal, BigDecimal actualTotal, String status, boolean hotelNotCheapest,
                          boolean transportNotCheapest, String justification) {
        public boolean notCheapest() {
            return hotelNotCheapest || transportNotCheapest;
        }
    }

    /** APPROVED and COMPLETED trips; a selected quote that costs more than the cheapest quote is "not cheapest". */
    public List<TripRow> trips(Integer clubId) {
        return jdbc.query("""
                SELECT t.id, t.club_id, c.name AS club_name, t.destination, t.departure_date, t.planned_total, t.actual_total,
                       t.status, t.selection_justification,
                       EXISTS (SELECT 1 FROM hotel_bookings h WHERE h.trip_id = t.id AND h.is_selected
                               AND h.cost > (SELECT MIN(h2.cost) FROM hotel_bookings h2 WHERE h2.trip_id = t.id)) AS hotel_nc,
                       EXISTS (SELECT 1 FROM transport_bookings b WHERE b.trip_id = t.id AND b.is_selected
                               AND b.cost > (SELECT MIN(b2.cost) FROM transport_bookings b2 WHERE b2.trip_id = t.id)) AS transport_nc
                FROM trips t JOIN clubs c ON c.id = t.club_id
                WHERE t.status IN ('APPROVED', 'COMPLETED') AND (:clubId IS NULL OR t.club_id = :clubId)
                ORDER BY t.departure_date DESC, t.id DESC
                """, club(clubId), (rs, i) -> new TripRow(rs.getInt("id"), rs.getInt("club_id"), rs.getString("club_name"),
                rs.getString("destination"), rs.getObject("departure_date", LocalDate.class), rs.getBigDecimal("planned_total"),
                rs.getBigDecimal("actual_total"), rs.getString("status"), rs.getBoolean("hotel_nc"),
                rs.getBoolean("transport_nc"), rs.getString("selection_justification")));
    }

    public record TransferRow(int id, int toClubId, String toClub, Integer fromClubId, String fromClub, String playerName,
                              BigDecimal fee, BigDecimal commission, String agentName, String status, LocalDate date,
                              String feeExplanation) {
    }

    /** PENDING and APPROVED transfers in or out of the club. */
    public List<TransferRow> transfers(Integer clubId) {
        return jdbc.query("""
                SELECT t.id, t.to_club_id, tc.name AS to_club, t.from_club_id, fc.name AS from_club,
                       CONCAT(p.first_name, ' ', p.last_name) AS player_name, t.fee, t.agent_commission, a.full_name AS agent,
                       t.status, COALESCE(t.transfer_date, DATE(t.created_at)) AS d, t.fee_explanation
                FROM transfers t JOIN clubs tc ON tc.id = t.to_club_id LEFT JOIN clubs fc ON fc.id = t.from_club_id
                JOIN players p ON p.id = t.player_id LEFT JOIN agents a ON a.id = t.agent_id
                WHERE t.status IN ('PENDING', 'APPROVED') AND (:clubId IS NULL OR t.to_club_id = :clubId OR t.from_club_id = :clubId)
                ORDER BY d DESC, t.id DESC
                """, club(clubId), (rs, i) -> new TransferRow(rs.getInt("id"), rs.getInt("to_club_id"), rs.getString("to_club"),
                rs.getObject("from_club_id", Integer.class), rs.getString("from_club"), rs.getString("player_name"),
                money(rs, "fee"), money(rs, "agent_commission"), rs.getString("agent"), rs.getString("status"),
                rs.getObject("d", LocalDate.class), rs.getString("fee_explanation")));
    }

    public record CommercialRow(int paymentId, Integer clubId, String clubName, String sponsorName, String type,
                                BigDecimal amount, LocalDate dueDate) {
    }

    /** Sponsor / TV payments not received and not cancelled, due before 'dueBefore'. */
    public List<CommercialRow> overduePayments(Integer clubId, LocalDate dueBefore) {
        return jdbc.query("""
                SELECT cp.id, sc.club_id, c.name AS club_name, sc.sponsor_name, sc.type, cp.amount, cp.due_date
                FROM commercial_payments cp JOIN sponsorship_contracts sc ON sc.id = cp.contract_id
                LEFT JOIN clubs c ON c.id = sc.club_id
                WHERE cp.received_date IS NULL AND NOT cp.is_cancelled AND cp.due_date < :before
                  AND (:clubId IS NULL OR sc.club_id = :clubId)
                ORDER BY cp.due_date, cp.id
                """, club(clubId).addValue("before", dueBefore), (rs, i) -> new CommercialRow(rs.getInt("id"),
                rs.getObject("club_id", Integer.class), rs.getString("club_name"), rs.getString("sponsor_name"),
                rs.getString("type"), money(rs, "amount"), rs.getObject("due_date", LocalDate.class)));
    }

    public record ContractRow(int id, String sponsorName, String type, BigDecimal value, LocalDate startDate, LocalDate endDate,
                              LocalDate endedOn, String schedule) {
    }

    public List<ContractRow> commercialContracts(Integer clubId) {
        return jdbc.query("""
                SELECT id, sponsor_name, type, value, start_date, end_date, ended_on, payment_schedule
                FROM sponsorship_contracts WHERE club_id = :clubId ORDER BY start_date DESC, id DESC
                """, club(clubId), (rs, i) -> new ContractRow(rs.getInt("id"), rs.getString("sponsor_name"), rs.getString("type"),
                money(rs, "value"), rs.getObject("start_date", LocalDate.class), rs.getObject("end_date", LocalDate.class),
                rs.getObject("ended_on", LocalDate.class), rs.getString("payment_schedule")));
    }

    public record ReversalRow(int incomeId, int clubId, String clubName, BigDecimal amount, LocalDate date) {
    }

    public List<ReversalRow> reversals(Integer clubId, LocalDate since) {
        return jdbc.query("""
                SELECT i.id, i.club_id, c.name AS club_name, i.amount, i.date FROM incomes i JOIN clubs c ON c.id = i.club_id
                WHERE i.is_reversal AND i.date >= :since AND (:clubId IS NULL OR i.club_id = :clubId) ORDER BY i.date, i.id
                """, club(clubId).addValue("since", since), (rs, i) -> new ReversalRow(rs.getInt("id"), rs.getInt("club_id"),
                rs.getString("club_name"), money(rs, "amount"), rs.getObject("date", LocalDate.class)));
    }

    public record LossRow(int movementId, int clubId, String clubName, String itemName, int quantity, LocalDateTime date,
                          String reason) {
    }

    /** Inventory items recorded as LOST since the given day. */
    public List<LossRow> losses(Integer clubId, LocalDate since) {
        return jdbc.query("""
                SELECT m.id, it.club_id, c.name AS club_name, it.item_name, m.quantity, m.date, m.reason
                FROM stock_movements m JOIN inventory_items it ON it.id = m.item_id JOIN clubs c ON c.id = it.club_id
                WHERE m.type = 'LOST' AND m.date >= :since AND (:clubId IS NULL OR it.club_id = :clubId)
                ORDER BY m.date DESC, m.id DESC
                """, club(clubId).addValue("since", since.atStartOfDay()), (rs, i) -> new LossRow(rs.getInt("id"),
                rs.getInt("club_id"), rs.getString("club_name"), rs.getString("item_name"), rs.getInt("quantity"),
                time(rs, "date"), rs.getString("reason")));
    }

    /** Wage compliance of one club: wage rows due so far, paid on time (status PAID), unpaid total. */
    public record WageCompliance(long rowsDue, long paidOnTime, BigDecimal unpaidTotal) {
        public BigDecimal onTimePercent() {
            return rowsDue == 0 ? null : BigDecimal.valueOf(paidOnTime * 100).divide(BigDecimal.valueOf(rowsDue), 1,
                    java.math.RoundingMode.HALF_UP);
        }
    }

    public WageCompliance wageCompliance(Integer clubId, LocalDate today) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS due, COALESCE(SUM(w.status = 'PAID'), 0) AS on_time,
                       COALESCE(SUM(GREATEST(w.amount_due - COALESCE(w.amount_paid, 0), 0)), 0) AS unpaid
                FROM wage_payments w JOIN contracts ct ON ct.id = w.contract_id
                WHERE ct.club_id = :clubId AND w.month <= :today
                """, club(clubId).addValue("today", today), (rs, i) -> new WageCompliance(rs.getLong("due"),
                rs.getLong("on_time"), money(rs, "unpaid")));
    }
}
