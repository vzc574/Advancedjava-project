package et.epl.repository;

import et.epl.dto.publicpages.ClubListItem;
import et.epl.dto.publicpages.ClubPageDto;
import et.epl.dto.publicpages.TransparencyDto;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Read-only SQL for the public pages (no login). All totals are calculated by MySQL.
 * PRIVACY: these queries return club-level data only - never player names with money, national ids,
 * user names, receipts or audit entries.
 */
@Repository
public class PublicQueries {

    private final NamedParameterJdbcTemplate jdbc;

    public PublicQueries(DataSource dataSource) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
    }

    private static BigDecimal money(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** Every season that has fixtures, funding or a budget, newest first. */
    public List<String> seasons() {
        return jdbc.queryForList("""
                SELECT season FROM (
                    SELECT season FROM fixtures
                    UNION SELECT budget_year FROM government_funding
                    UNION SELECT season FROM budgets
                ) s ORDER BY season DESC
                """, Map.of(), String.class);
    }

    /** Government funding of all clubs for one budget year. */
    public BigDecimal governmentFunding(String season) {
        return money(jdbc.queryForObject("SELECT SUM(amount) FROM government_funding WHERE budget_year = :season",
                Map.of("season", season), BigDecimal.class));
    }

    // ------------------------------------------------------------------ transparency

    /*
     * One row per club. Each derived table aggregates one table ONCE (GROUP BY club):
     *   g = government funding of the budget year, i = net income by source, e = approved + paid expenses
     *   by category, w = wages of the season months (paid, unpaid, and how many finished months were PAID on time).
     */
    private static final String TRANSPARENCY = """
            SELECT c.id, c.name, c.licence_status,
                   COALESCE(g.total, 0) AS gov,
                   COALESCE(i.total, 0) AS income, COALESCE(i.tickets, 0) AS inc_tickets, COALESCE(i.sponsor, 0) AS inc_sponsor,
                   COALESCE(i.tv, 0) AS inc_tv, COALESCE(i.other, 0) AS inc_other,
                   COALESCE(e.total, 0) AS spent, COALESCE(e.wages, 0) AS exp_wages, COALESCE(e.travel, 0) AS exp_travel,
                   COALESCE(e.hotel, 0) AS exp_hotel, COALESCE(e.transport, 0) AS exp_transport,
                   COALESCE(e.equipment, 0) AS exp_equipment, COALESCE(e.other, 0) AS exp_other,
                   COALESCE(w.paid, 0) AS wages_paid, COALESCE(w.unpaid, 0) AS wages_unpaid, w.on_time AS on_time
            FROM clubs c
            LEFT JOIN (SELECT club_id, SUM(amount) AS total FROM government_funding
                       WHERE budget_year = :season GROUP BY club_id) g ON g.club_id = c.id
            LEFT JOIN (SELECT club_id,
                              SUM(CASE WHEN is_reversal THEN -amount ELSE amount END) AS total,
                              SUM(CASE WHEN source = 'TICKETS' THEN (CASE WHEN is_reversal THEN -amount ELSE amount END) ELSE 0 END) AS tickets,
                              SUM(CASE WHEN source = 'SPONSOR' THEN (CASE WHEN is_reversal THEN -amount ELSE amount END) ELSE 0 END) AS sponsor,
                              SUM(CASE WHEN source = 'TV'      THEN (CASE WHEN is_reversal THEN -amount ELSE amount END) ELSE 0 END) AS tv,
                              SUM(CASE WHEN source NOT IN ('TICKETS','SPONSOR','TV')
                                       THEN (CASE WHEN is_reversal THEN -amount ELSE amount END) ELSE 0 END) AS other
                       FROM incomes WHERE date >= :from AND date < :to GROUP BY club_id) i ON i.club_id = c.id
            LEFT JOIN (SELECT club_id, SUM(amount) AS total,
                              SUM(CASE WHEN category = 'WAGES'     THEN amount ELSE 0 END) AS wages,
                              SUM(CASE WHEN category = 'TRAVEL'    THEN amount ELSE 0 END) AS travel,
                              SUM(CASE WHEN category = 'HOTEL'     THEN amount ELSE 0 END) AS hotel,
                              SUM(CASE WHEN category = 'TRANSPORT' THEN amount ELSE 0 END) AS transport,
                              SUM(CASE WHEN category = 'EQUIPMENT' THEN amount ELSE 0 END) AS equipment,
                              SUM(CASE WHEN category NOT IN ('WAGES','TRAVEL','HOTEL','TRANSPORT','EQUIPMENT')
                                       THEN amount ELSE 0 END) AS other
                       FROM expenses WHERE status IN ('APPROVED','PAID') AND request_date >= :from AND request_date < :to
                       GROUP BY club_id) e ON e.club_id = c.id
            LEFT JOIN (SELECT ct.club_id, SUM(wp.amount_paid) AS paid, SUM(wp.amount_due - wp.amount_paid) AS unpaid,
                              CAST(100 * SUM(wp.month < :thisMonth AND wp.status = 'PAID')
                                   / NULLIF(SUM(wp.month < :thisMonth), 0) AS DECIMAL(5,1)) AS on_time
                       FROM wage_payments wp JOIN contracts ct ON ct.id = wp.contract_id
                       WHERE wp.month >= :from AND wp.month < :to GROUP BY ct.club_id) w ON w.club_id = c.id
            """;

    private static final RowMapper<TransparencyDto.ClubLine> CLUB_LINE = (rs, n) -> {
        BigDecimal income = money(rs.getBigDecimal("income"));
        BigDecimal spent = money(rs.getBigDecimal("spent"));
        return new TransparencyDto.ClubLine(rs.getInt("id"), rs.getString("name"), rs.getString("licence_status"),
                money(rs.getBigDecimal("gov")), income, money(rs.getBigDecimal("inc_tickets")),
                money(rs.getBigDecimal("inc_sponsor")), money(rs.getBigDecimal("inc_tv")), money(rs.getBigDecimal("inc_other")),
                money(rs.getBigDecimal("exp_wages")), money(rs.getBigDecimal("exp_travel")), money(rs.getBigDecimal("exp_hotel")),
                money(rs.getBigDecimal("exp_transport")), money(rs.getBigDecimal("exp_equipment")),
                money(rs.getBigDecimal("exp_other")), spent, income.subtract(spent), rs.getBigDecimal("on_time"),
                money(rs.getBigDecimal("wages_paid")), money(rs.getBigDecimal("wages_unpaid")));
    };

    private static MapSqlParameterSource transparencyParams(String season, LocalDate from, LocalDate to, LocalDate thisMonth) {
        return new MapSqlParameterSource("season", season).addValue("from", from).addValue("to", to)
                .addValue("thisMonth", thisMonth);
    }

    /** thisMonth = first day of the current month: earlier wage months are "over" and count for on-time %. */
    public List<TransparencyDto.ClubLine> transparencyByClub(String season, LocalDate from, LocalDate to, LocalDate thisMonth) {
        return jdbc.query(TRANSPARENCY + " ORDER BY c.name", transparencyParams(season, from, to, thisMonth), CLUB_LINE);
    }

    /** League totals, summed by MySQL over the per-club rows. */
    public TransparencyDto.Totals transparencyTotals(String season, LocalDate from, LocalDate to, LocalDate thisMonth) {
        return jdbc.queryForObject("SELECT SUM(gov) AS gov, SUM(income) AS income, SUM(spent) AS spent, "
                        + "SUM(wages_paid) AS paid, SUM(wages_unpaid) AS unpaid FROM (" + TRANSPARENCY + ") t",
                transparencyParams(season, from, to, thisMonth), (rs, n) -> new TransparencyDto.Totals(
                        money(rs.getBigDecimal("gov")), money(rs.getBigDecimal("income")), money(rs.getBigDecimal("spent")),
                        money(rs.getBigDecimal("paid")), money(rs.getBigDecimal("unpaid"))));
    }

    // ------------------------------------------------------------------ clubs

    private static final String CLUB_SELECT = """
            SELECT c.id, c.name, c.city, c.logo_url, c.licence_status, c.founded_year, s.name AS stadium_name,
                   c.primary_color, c.secondary_color, c.short_description,
                   (SELECT COUNT(*) FROM players p WHERE p.club_id = c.id AND p.status IN ('ACTIVE','INJURED','SUSPENDED')) AS players
            FROM clubs c LEFT JOIN stadiums s ON s.id = c.stadium_id
            """;

    private static final RowMapper<ClubListItem> CLUB = (rs, n) -> new ClubListItem(rs.getInt("id"), rs.getString("name"),
            rs.getString("city"), rs.getString("logo_url"), rs.getString("licence_status"),
            (Integer) rs.getObject("founded_year"), rs.getString("stadium_name"), rs.getLong("players"),
            rs.getString("primary_color"), rs.getString("secondary_color"), rs.getString("short_description"));

    public List<ClubListItem> clubs() {
        return jdbc.query(CLUB_SELECT + " ORDER BY c.name", Map.of(), CLUB);
    }

    public List<ClubListItem> club(Integer id) {
        return jdbc.query(CLUB_SELECT + " WHERE c.id = :id", Map.of("id", id), CLUB);
    }

    /** president, stadium city and capacity of a club (or an empty list). */
    public List<Object[]> clubExtra(Integer id) {
        return jdbc.query("""
                SELECT c.president, s.city, s.capacity FROM clubs c LEFT JOIN stadiums s ON s.id = c.stadium_id WHERE c.id = :id
                """, Map.of("id", id), (rs, n) -> new Object[]{rs.getString("president"), rs.getString("city"),
                rs.getObject("capacity")});
    }

    /** Public squad list: name, position, shirt number, status, photo. No wages, no national ids, no birth dates. */
    public List<ClubPageDto.SquadPlayer> squad(Integer clubId) {
        return jdbc.query("""
                SELECT CONCAT(first_name, ' ', last_name) AS name, position, shirt_number, status, photo_url
                FROM players WHERE club_id = :clubId AND status IN ('ACTIVE','INJURED','SUSPENDED')
                ORDER BY FIELD(position, 'GK', 'DEF', 'MID', 'FWD'), shirt_number, last_name
                """, Map.of("clubId", clubId), (rs, n) -> new ClubPageDto.SquadPlayer(rs.getString("name"),
                rs.getString("position"), (Integer) rs.getObject("shirt_number"), rs.getString("status"),
                rs.getString("photo_url")));
    }

    public List<ClubPageDto.TrophyLine> trophies(Integer clubId) {
        return jdbc.query("""
                SELECT t.name, t.type, ct.season FROM club_trophies ct JOIN trophies t ON t.id = ct.trophy_id
                WHERE ct.club_id = :clubId ORDER BY ct.season DESC, t.name
                """, Map.of("clubId", clubId), (rs, n) -> new ClubPageDto.TrophyLine(rs.getString("name"),
                rs.getString("type"), rs.getString("season")));
    }
}
