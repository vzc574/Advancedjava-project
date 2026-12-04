package et.epl.report;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Everything a report writer needs. The writers (PDF, Excel) only lay it out; all numbers come from SQL.
 * Row values: String, BigDecimal (money / percent), LocalDate, Integer / Long, or null.
 * Totals are added for every MONEY column.
 */
public record ReportData(
        String leagueName,
        String clubName,
        String title,
        String period,
        String generatedBy,
        LocalDateTime generatedAt,
        List<Column> columns,
        List<List<Object>> rows,
        String fileBaseName) {

    public enum Kind { TEXT, MONEY, DATE, NUMBER, PERCENT }

    public record Column(String header, Kind kind, int width) {
    }

    /** Sum of a MONEY column (for the PDF totals row; Excel uses a SUM formula). */
    public BigDecimal total(int columnIndex) {
        BigDecimal sum = BigDecimal.ZERO;
        for (List<Object> row : rows) {
            if (row.get(columnIndex) instanceof BigDecimal b) {
                sum = sum.add(b);
            }
        }
        return sum;
    }

    public boolean hasTotals() {
        return columns.stream().anyMatch(c -> c.kind() == Kind.MONEY);
    }
}
