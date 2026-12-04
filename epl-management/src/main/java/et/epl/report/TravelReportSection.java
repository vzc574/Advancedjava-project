package et.epl.report;

import et.epl.config.AppProperties;
import et.epl.report.ReportData.Column;
import et.epl.report.ReportData.Kind;
import et.epl.service.ReportService;
import et.epl.service.TripCalculator;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The "Travel" report (Stage 9), added to ReportService as a ReportSection:
 * trips departing in the period with planned vs actual cost and the over-budget flag.
 */
@Component
public class TravelReportSection implements ReportService.ReportSection {

    private final NamedParameterJdbcTemplate jdbc;
    private final AppProperties app;

    public TravelReportSection(DataSource dataSource, AppProperties app) {
        this.jdbc = new NamedParameterJdbcTemplate(dataSource);
        this.app = app;
    }

    @Override
    public ReportType type() {
        return ReportType.TRAVEL;
    }

    @Override
    public List<Column> columns() {
        return List.of(new Column("Destination", Kind.TEXT, 14), new Column("Departure", Kind.DATE, 11),
                new Column("Return", Kind.DATE, 11), new Column("Travellers", Kind.NUMBER, 10),
                new Column("Status", Kind.TEXT, 11), new Column("Over budget", Kind.TEXT, 11),
                new Column("Hotel (ETB)", Kind.MONEY, 14), new Column("Transport (ETB)", Kind.MONEY, 14),
                new Column("Per diem (ETB)", Kind.MONEY, 14), new Column("Planned (ETB)", Kind.MONEY, 15),
                new Column("Actual (ETB)", Kind.MONEY, 15));
    }

    @Override
    public List<List<Object>> rows(Integer clubId, LocalDate from, LocalDate toExclusive) {
        int limit = app.trip().overBudgetPercent();
        return jdbc.query("""
                SELECT t.destination, t.departure_date, t.return_date, t.travelling_count, t.status,
                       (SELECT h.cost FROM hotel_bookings h WHERE h.trip_id = t.id AND h.is_selected) AS hotel,
                       (SELECT b.cost FROM transport_bookings b WHERE b.trip_id = t.id AND b.is_selected) AS transport,
                       (SELECT COALESCE(SUM(p.daily_amount * p.days), 0) FROM per_diems p WHERE p.trip_id = t.id) AS per_diem,
                       t.planned_total, t.actual_total
                FROM trips t
                WHERE t.club_id = :clubId AND t.departure_date >= :from AND t.departure_date < :to
                ORDER BY t.departure_date, t.id
                """, new MapSqlParameterSource("clubId", clubId).addValue("from", from).addValue("to", toExclusive),
                (rs, n) -> {
                    BigDecimal planned = rs.getBigDecimal("planned_total");
                    BigDecimal actual = rs.getBigDecimal("actual_total");
                    String over = actual == null ? "-" : (TripCalculator.isOverBudget(planned, actual, limit) ? "YES" : "No");
                    return new ArrayList<>(Arrays.asList(rs.getString("destination"),
                            rs.getObject("departure_date", LocalDate.class), rs.getObject("return_date", LocalDate.class),
                            rs.getObject("travelling_count"), rs.getString("status"), over, rs.getBigDecimal("hotel"),
                            rs.getBigDecimal("transport"), rs.getBigDecimal("per_diem"), planned, actual));
                });
    }
}
