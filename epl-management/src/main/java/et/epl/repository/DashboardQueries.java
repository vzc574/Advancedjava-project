package et.epl.repository;

import et.epl.dto.AuditRow;
import et.epl.dto.ContractEnding;
import et.epl.dto.NamedAmount;
import et.epl.dto.NamedCount;
import et.epl.dto.dashboard.AdminDashboardDto;
import et.epl.dto.dashboard.DirectorDashboardDto;
import et.epl.dto.dashboard.GovernmentDashboardDto;
import et.epl.dto.dashboard.ManagerDashboardDto;
import et.epl.dto.dashboard.PlayerDashboardDto;
import et.epl.entity.enums.AuditAction;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * The aggregate SQL behind the five dashboards. Every total, count and average is calculated by MySQL
 * (SUM / COUNT / AVG and the views v_unpaid_wages, v_player_form, v_player_season_stats, v_top_scorers);
 * Java never loads all rows to add them up.
 *
 * Common parameters:
 *   :from / :to  = the season period, from app.season-start to the day after app.season-end (to is exclusive)
 *   :largeExpense / :largeCash = the "high risk" limits (app.risk.*)
 * A "high-risk expense" is a non-rejected expense with amount >= largeExpense, or CASH with amount >= largeCash.
 */
@Repository
public class DashboardQueries {

    private final NamedParameterJdbcTemplate jdbc;

    public DashboardQueries(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    /** SQL condition for a high-risk expense (alias e). */
    private static final String HIGH_RISK =
            "(e.status <> 'REJECTED' AND (e.amount >= :largeExpense OR (e.payment_method = 'CASH' AND e.amount >= :largeCash)))";

    /** Net income: reversal rows count as minus (alias i). */
    private static final String NET_INCOME = "COALESCE(SUM(CASE WHEN i.is_reversal THEN -i.amount ELSE i.amount END), 0)";

    private static final RowMapper<AuditRow> AUDIT = (rs, i) -> new AuditRow(
            rs.getObject("timestamp", LocalDateTime.class), rs.getString("full_name"),
            AuditAction.valueOf(rs.getString("action")), rs.getString("table_name"),
            (Integer) rs.getObject("record_id"), rs.getString("new_value"));

    private static BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    // =====================================================================================  PLAYER

    /**
     * Matches of suspension still to serve: the latest card with a suspension, minus the club's PLAYED
     * matches after that card's match (never below 0). Null if the player has no suspension at all.
     */
    public Integer suspensionMatchesLeft(Integer playerId) {
        List<Integer> left = jdbc.queryForList("""
                SELECT GREATEST(d.suspension_matches - (
                           SELECT COUNT(*) FROM fixtures f2
                           WHERE f2.status = 'PLAYED' AND f2.match_date > f.match_date
                             AND (f2.home_club_id = p.club_id OR f2.away_club_id = p.club_id)), 0)
                FROM discipline_records d
                JOIN fixtures f ON f.id = d.fixture_id
                JOIN players p ON p.id = d.player_id
                WHERE d.player_id = :playerId AND d.suspension_matches > 0
                ORDER BY f.match_date DESC LIMIT 1
                """, Map.of("playerId", playerId), Integer.class);
        return left.isEmpty() ? null : left.get(0);
    }

    /** Season statistics of a player (player_match_stats) + form (v_player_form) + awards. */
    public PlayerDashboardDto.SeasonStats playerSeasonStats(Integer playerId, String season) {
        return jdbc.queryForObject("""
                SELECT CAST(COALESCE(SUM(s.minutes_played > 0), 0) AS SIGNED) AS appearances,
                       CAST(COALESCE(SUM(s.goals), 0) AS SIGNED)            AS goals,
                       CAST(COALESCE(SUM(s.assists), 0) AS SIGNED)          AS assists,
                       CAST(COALESCE(SUM(s.minutes_played), 0) AS SIGNED)   AS minutes,
                       CAST(COALESCE(SUM(s.yellow_cards), 0) AS SIGNED)     AS yellows,
                       CAST(COALESCE(SUM(s.red_card), 0) AS SIGNED)         AS reds,
                       CAST(AVG(COALESCE(s.adjusted_rating, s.calculated_rating)) AS DECIMAL(4,2)) AS avg_rating,
                       (SELECT form_rating FROM v_player_form WHERE id = :playerId)              AS form_rating,
                       COALESCE((SELECT matches FROM v_player_form WHERE id = :playerId), 0)      AS form_matches,
                       (SELECT COUNT(*) FROM player_awards a WHERE a.player_id = :playerId)       AS awards
                FROM player_match_stats s
                JOIN fixtures f ON f.id = s.fixture_id
                WHERE s.player_id = :playerId AND f.season = :season
                """, Map.of("playerId", playerId, "season", season), (rs, i) -> new PlayerDashboardDto.SeasonStats(
                season, rs.getLong("appearances"), rs.getLong("goals"), rs.getLong("assists"), rs.getLong("minutes"),
                rs.getLong("yellows"), rs.getLong("reds"), rs.getBigDecimal("avg_rating"), rs.getBigDecimal("form_rating"),
                rs.getLong("form_matches"), rs.getLong("awards")));
    }

    // =====================================================================================  MANAGER

    /** Squad players (ACTIVE, INJURED, SUSPENDED) counted by position and status. Rows: position, status, count. */
    public List<Object[]> squadCounts(Integer clubId) {
        return jdbc.query("""
                SELECT position, status, COUNT(*) AS n FROM players
                WHERE club_id = :clubId AND status IN ('ACTIVE','INJURED','SUSPENDED')
                GROUP BY position, status
                """, Map.of("clubId", clubId), (rs, i) -> new Object[]{rs.getString("position"), rs.getString("status"), rs.getLong("n")});
    }

    public List<ManagerDashboardDto.InjuredPlayer> injuredPlayers(Integer clubId) {
        return jdbc.query("""
                SELECT CONCAT(first_name, ' ', last_name) AS name, injury_description, expected_return_date
                FROM players WHERE club_id = :clubId AND status = 'INJURED'
                ORDER BY expected_return_date IS NULL, expected_return_date, last_name
                """, Map.of("clubId", clubId), (rs, i) -> new ManagerDashboardDto.InjuredPlayer(rs.getString("name"),
                rs.getString("injury_description"), rs.getObject("expected_return_date", LocalDate.class)));
    }

    /** SUSPENDED players with the matches still to serve (same rule as suspensionMatchesLeft). */
    public List<ManagerDashboardDto.SuspendedPlayer> suspendedPlayers(Integer clubId) {
        return jdbc.query("""
                SELECT CONCAT(p.first_name, ' ', p.last_name) AS name,
                       COALESCE((SELECT GREATEST(d.suspension_matches - (
                                    SELECT COUNT(*) FROM fixtures f2
                                    WHERE f2.status = 'PLAYED' AND f2.match_date > f.match_date
                                      AND (f2.home_club_id = p.club_id OR f2.away_club_id = p.club_id)), 0)
                                 FROM discipline_records d JOIN fixtures f ON f.id = d.fixture_id
                                 WHERE d.player_id = p.id AND d.suspension_matches > 0
                                 ORDER BY f.match_date DESC LIMIT 1), 0) AS left_matches
                FROM players p WHERE p.club_id = :clubId AND p.status = 'SUSPENDED'
                ORDER BY p.last_name
                """, Map.of("clubId", clubId), (rs, i) -> new ManagerDashboardDto.SuspendedPlayer(rs.getString("name"),
                rs.getInt("left_matches")));
    }

    /** ACTIVE contracts ending within the next N days. withWage = false for the manager (no wages shown). */
    public List<ContractEnding> contractsEnding(Integer clubId, LocalDate today, int days, boolean withWage) {
        return jdbc.query("""
                SELECT CONCAT(p.first_name, ' ', p.last_name) AS name, c.end_date, DATEDIFF(c.end_date, :today) AS days_left,
                       c.monthly_wage
                FROM contracts c JOIN players p ON p.id = c.player_id
                WHERE c.club_id = :clubId AND c.status = 'ACTIVE' AND c.end_date BETWEEN :today AND :until
                ORDER BY c.end_date
                """, new MapSqlParameterSource("clubId", clubId).addValue("today", today).addValue("until", today.plusDays(days)),
                (rs, i) -> new ContractEnding(rs.getString("name"), rs.getObject("end_date", LocalDate.class),
                        rs.getLong("days_left"), withWage ? rs.getBigDecimal("monthly_wage") : null));
    }

    /** Best average rating this season, only players with at least minApps appearances (v_player_season_stats). */
    public List<ManagerDashboardDto.RatedPlayer> bestRated(Integer clubId, String season, int minApps, int limit) {
        return jdbc.query("""
                SELECT player_name, appearances, average_rating FROM v_player_season_stats
                WHERE club_id = :clubId AND season = :season AND appearances >= :minApps AND average_rating IS NOT NULL
                ORDER BY average_rating DESC, appearances DESC LIMIT :limit
                """, new MapSqlParameterSource("clubId", clubId).addValue("season", season).addValue("minApps", minApps)
                .addValue("limit", limit), (rs, i) -> new ManagerDashboardDto.RatedPlayer(rs.getString("player_name"),
                rs.getLong("appearances"), rs.getBigDecimal("average_rating")));
    }

    /** Items with quantity BELOW the minimum. */
    public List<ManagerDashboardDto.LowStockItem> lowStock(Integer clubId) {
        return jdbc.query("""
                SELECT item_name, category, quantity, min_quantity FROM inventory_items
                WHERE club_id = :clubId AND quantity < min_quantity ORDER BY (min_quantity - quantity) DESC, item_name
                """, Map.of("clubId", clubId), (rs, i) -> new ManagerDashboardDto.LowStockItem(rs.getString("item_name"),
                rs.getString("category"), rs.getInt("quantity"), rs.getInt("min_quantity")));
    }

    /** The user's own spending requests counted by status. */
    public ManagerDashboardDto.RequestCounts requestCounts(Integer userId) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(status = 'PENDING'), 0) AS pending, COALESCE(SUM(status = 'APPROVED'), 0) AS approved,
                       COALESCE(SUM(status = 'REJECTED'), 0) AS rejected, COALESCE(SUM(status = 'PAID'), 0) AS paid
                FROM expenses WHERE requested_by = :userId
                """, Map.of("userId", userId), (rs, i) -> new ManagerDashboardDto.RequestCounts(rs.getLong("pending"),
                rs.getLong("approved"), rs.getLong("rejected"), rs.getLong("paid")));
    }

    // =====================================================================================  DIRECTOR

    private MapSqlParameterSource seasonParams(Integer clubId, String season, LocalDate from, LocalDate to,
                                               BigDecimal largeExpense, BigDecimal largeCash) {
        return new MapSqlParameterSource("clubId", clubId).addValue("season", season).addValue("from", from)
                .addValue("to", to).addValue("largeExpense", largeExpense).addValue("largeCash", largeCash);
    }

    /** The finance cards of one club for the season. */
    public DirectorDashboardDto.Cards directorCards(Integer clubId, String season, LocalDate from, LocalDate to,
                                                    BigDecimal largeExpense, BigDecimal largeCash) {
        return jdbc.queryForObject("""
                SELECT
                  (SELECT COALESCE(SUM(g.amount), 0) FROM government_funding g
                    WHERE g.club_id = :clubId AND g.budget_year = :season)                                     AS gov,
                  (SELECT %s
                     FROM incomes i WHERE i.club_id = :clubId AND i.date >= :from AND i.date < :to)            AS income,
                  (SELECT COALESCE(SUM(e.amount), 0) FROM expenses e WHERE e.club_id = :clubId
                    AND e.status IN ('APPROVED','PAID') AND e.request_date >= :from AND e.request_date < :to)    AS spent,
                  (SELECT COUNT(*) FROM expenses e WHERE e.club_id = :clubId AND e.status = 'PENDING')         AS pending,
                  (SELECT COALESCE(SUM(u.amount_owed), 0) FROM v_unpaid_wages u WHERE u.club_id = :clubId)     AS unpaid,
                  (SELECT COUNT(DISTINCT u.player_id) FROM v_unpaid_wages u WHERE u.club_id = :clubId)        AS unpaid_players,
                  (SELECT COUNT(*) FROM expenses e WHERE e.club_id = :clubId
                    AND e.request_date >= :from AND e.request_date < :to AND %s)                                AS high_risk
                """.formatted(NET_INCOME, HIGH_RISK), seasonParams(clubId, season, from, to, largeExpense, largeCash), (rs, i) -> {
            BigDecimal income = money(rs.getBigDecimal("income"));
            BigDecimal spent = money(rs.getBigDecimal("spent"));
            return new DirectorDashboardDto.Cards(money(rs.getBigDecimal("gov")), income, spent, income.subtract(spent),
                    rs.getLong("pending"), money(rs.getBigDecimal("unpaid")), rs.getLong("unpaid_players"),
                    rs.getLong("high_risk"));
        });
    }

    /** Planned budget per category and what was used (approved + paid) in the season. Rows: category, planned, used. */
    public List<Object[]> budgetUsage(Integer clubId, String season, LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT b.category, b.planned_amount,
                       (SELECT COALESCE(SUM(e.amount), 0) FROM expenses e
                         WHERE e.club_id = b.club_id AND e.category = b.category AND e.status IN ('APPROVED','PAID')
                           AND e.request_date >= :from AND e.request_date < :to) AS used
                FROM budgets b WHERE b.club_id = :clubId AND b.season = :season ORDER BY b.category
                """, new MapSqlParameterSource("clubId", clubId).addValue("season", season).addValue("from", from)
                .addValue("to", to), (rs, i) -> new Object[]{rs.getString("category"), rs.getBigDecimal("planned_amount"),
                money(rs.getBigDecimal("used"))});
    }

    /** Net income per month ("2026-11") since a date. */
    public Map<String, BigDecimal> incomeByMonth(Integer clubId, LocalDate since) {
        return monthMap("""
                SELECT DATE_FORMAT(i.date, '%%Y-%%m') AS ym, %s AS total
                FROM incomes i WHERE i.club_id = :clubId AND i.date >= :since GROUP BY ym
                """.formatted(NET_INCOME), clubId, since);
    }

    /** Approved + paid expenses per month ("2026-11") since a date. */
    public Map<String, BigDecimal> expensesByMonth(Integer clubId, LocalDate since) {
        return monthMap("""
                SELECT DATE_FORMAT(e.request_date, '%Y-%m') AS ym, COALESCE(SUM(e.amount), 0) AS total
                FROM expenses e WHERE e.club_id = :clubId AND e.status IN ('APPROVED','PAID') AND e.request_date >= :since
                GROUP BY ym
                """, clubId, since);
    }

    private Map<String, BigDecimal> monthMap(String sql, Integer clubId, LocalDate since) {
        Map<String, BigDecimal> map = new java.util.HashMap<>();
        jdbc.query(sql, new MapSqlParameterSource("clubId", clubId).addValue("since", since),
                rs -> { map.put(rs.getString("ym"), money(rs.getBigDecimal("total"))); });
        return map;
    }

    /** Net income per source in the season, biggest first. */
    public List<NamedAmount> incomeBySource(Integer clubId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT i.source, %s AS total FROM incomes i
                WHERE i.club_id = :clubId AND i.date >= :from AND i.date < :to
                GROUP BY i.source ORDER BY total DESC
                """.formatted(NET_INCOME), new MapSqlParameterSource("clubId", clubId).addValue("from", from).addValue("to", to),
                (rs, i) -> new NamedAmount(rs.getString("source"), money(rs.getBigDecimal("total"))));
    }

    /** Sponsor payments that were due before today and are not received. */
    public List<DirectorDashboardDto.OverduePayment> overdueSponsorPayments(Integer clubId, LocalDate today) {
        return jdbc.query("""
                SELECT sc.sponsor_name, sc.type, cp.amount, cp.due_date, DATEDIFF(:today, cp.due_date) AS days_overdue
                FROM commercial_payments cp JOIN sponsorship_contracts sc ON sc.id = cp.contract_id
                WHERE sc.club_id = :clubId AND cp.received_date IS NULL AND cp.due_date < :today
                ORDER BY cp.due_date
                """, new MapSqlParameterSource("clubId", clubId).addValue("today", today),
                (rs, i) -> new DirectorDashboardDto.OverduePayment(rs.getString("sponsor_name"), rs.getString("type"),
                        rs.getBigDecimal("amount"), rs.getObject("due_date", LocalDate.class), rs.getLong("days_overdue")));
    }

    /** Latest audit entries made by users of one club (audit_log has no club column: the user's club counts). */
    public List<AuditRow> clubAudit(Integer clubId, int limit) {
        return jdbc.query("""
                SELECT a.timestamp, u.full_name, a.action, a.table_name, a.record_id, a.new_value
                FROM audit_log a JOIN users u ON u.id = a.user_id
                WHERE u.club_id = :clubId ORDER BY a.id DESC LIMIT :limit
                """, new MapSqlParameterSource("clubId", clubId).addValue("limit", limit), AUDIT);
    }

    // =====================================================================================  ADMIN

    public AdminDashboardDto.Cards adminCards(LocalDate from, LocalDate to, BigDecimal largeExpense, BigDecimal largeCash) {
        return jdbc.queryForObject("""
                SELECT (SELECT COUNT(*) FROM clubs)                                              AS clubs,
                       (SELECT COUNT(*) FROM players WHERE status = 'ACTIVE')                     AS active_players,
                       (SELECT COUNT(*) FROM players WHERE status = 'PENDING')                    AS pending_players,
                       (SELECT COUNT(*) FROM transfers WHERE status = 'PENDING')                  AS pending_transfers,
                       (SELECT COUNT(*) FROM complaints WHERE status IN ('OPEN','IN_REVIEW'))     AS open_complaints,
                       (SELECT COALESCE(SUM(amount_owed), 0) FROM v_unpaid_wages)                 AS unpaid,
                       (SELECT COUNT(*) FROM expenses e WHERE e.request_date >= :from AND e.request_date < :to
                          AND %s)                                                                AS high_risk
                """.formatted(HIGH_RISK), new MapSqlParameterSource("from", from).addValue("to", to).addValue("largeExpense", largeExpense)
                .addValue("largeCash", largeCash), (rs, i) -> new AdminDashboardDto.Cards(rs.getLong("clubs"),
                rs.getLong("active_players"), rs.getLong("pending_players"), rs.getLong("pending_transfers"),
                rs.getLong("open_complaints"), money(rs.getBigDecimal("unpaid")), rs.getLong("high_risk")));
    }

    public List<NamedCount> clubsByLicence() {
        return jdbc.query("SELECT licence_status, COUNT(*) AS n FROM clubs GROUP BY licence_status ORDER BY n DESC",
                Map.of(), (rs, i) -> new NamedCount(rs.getString("licence_status") == null ? "UNKNOWN"
                        : rs.getString("licence_status"), rs.getLong("n")));
    }

    /** Clubs with the most unpaid wages (v_unpaid_wages). */
    public List<AdminDashboardDto.ClubUnpaid> clubsMostUnpaid(int limit) {
        return jdbc.query("""
                SELECT c.id, c.name, SUM(u.amount_owed) AS owed, COUNT(DISTINCT u.player_id) AS players
                FROM v_unpaid_wages u JOIN clubs c ON c.id = u.club_id
                GROUP BY c.id, c.name ORDER BY owed DESC LIMIT :limit
                """, Map.of("limit", limit), (rs, i) -> new AdminDashboardDto.ClubUnpaid(rs.getInt("id"), rs.getString("name"),
                money(rs.getBigDecimal("owed")), rs.getLong("players")));
    }

    public List<AuditRow> latestAudit(int limit) {
        return jdbc.query("""
                SELECT a.timestamp, u.full_name, a.action, a.table_name, a.record_id, a.new_value
                FROM audit_log a LEFT JOIN users u ON u.id = a.user_id ORDER BY a.id DESC LIMIT :limit
                """, Map.of("limit", limit), AUDIT);
    }

    // =====================================================================================  GOVERNMENT

    private static final String CLUB_FIGURES = """
            SELECT c.id, c.name,
              (SELECT COALESCE(SUM(g.amount), 0) FROM government_funding g
                WHERE g.club_id = c.id AND g.budget_year = :season)                                           AS gov,
              (SELECT %s FROM incomes i WHERE i.club_id = c.id AND i.date >= :from AND i.date < :to)            AS income,
              (SELECT COALESCE(SUM(e.amount), 0) FROM expenses e WHERE e.club_id = c.id
                AND e.status IN ('APPROVED','PAID') AND e.request_date >= :from AND e.request_date < :to)       AS spent,
              (SELECT COALESCE(SUM(u.amount_owed), 0) FROM v_unpaid_wages u WHERE u.club_id = c.id)            AS unpaid,
              (SELECT COUNT(*) FROM v_unpaid_wages u WHERE u.club_id = c.id AND u.months_unpaid >= 2)          AS unpaid_2plus,
              (SELECT COUNT(*) FROM expenses e WHERE e.club_id = c.id AND e.status = 'PENDING')                AS pending,
              (SELECT COUNT(*) FROM expenses e WHERE e.club_id = c.id
                AND e.request_date >= :from AND e.request_date < :to AND %s)                                  AS high_risk,
              (SELECT COUNT(*) FROM expenses e WHERE e.club_id = c.id AND e.status = 'REJECTED'
                AND e.request_date >= :from AND e.request_date < :to)                                         AS rejected,
              (SELECT COUNT(*) FROM complaints co JOIN players p ON p.id = co.player_id
                WHERE p.club_id = c.id AND co.status IN ('OPEN','IN_REVIEW'))                                 AS open_complaints
            FROM clubs c
            """.formatted(NET_INCOME, HIGH_RISK);

    /** One row of figures per club for the season. */
    public List<GovernmentDashboardDto.ClubFigures> clubFigures(String season, LocalDate from, LocalDate to,
                                                                BigDecimal largeExpense, BigDecimal largeCash) {
        return jdbc.query(CLUB_FIGURES, seasonParams(null, season, from, to, largeExpense, largeCash),
                (rs, i) -> new GovernmentDashboardDto.ClubFigures(rs.getInt("id"), rs.getString("name"),
                        money(rs.getBigDecimal("gov")), money(rs.getBigDecimal("income")), money(rs.getBigDecimal("spent")),
                        money(rs.getBigDecimal("unpaid")), rs.getLong("unpaid_2plus"), rs.getLong("pending"),
                        rs.getLong("high_risk"), rs.getLong("rejected"), rs.getLong("open_complaints")));
    }

    /** League totals for the season (summed by MySQL over the per-club figures). */
    public GovernmentDashboardDto.Totals leagueTotals(String season, LocalDate from, LocalDate to,
                                                      BigDecimal largeExpense, BigDecimal largeCash) {
        return jdbc.queryForObject("SELECT SUM(gov) AS gov, SUM(income) AS income, SUM(spent) AS spent, SUM(unpaid) AS unpaid "
                        + "FROM (" + CLUB_FIGURES + ") t",
                seasonParams(null, season, from, to, largeExpense, largeCash),
                (rs, i) -> new GovernmentDashboardDto.Totals(money(rs.getBigDecimal("gov")), money(rs.getBigDecimal("income")),
                        money(rs.getBigDecimal("spent")), money(rs.getBigDecimal("unpaid"))));
    }
}
