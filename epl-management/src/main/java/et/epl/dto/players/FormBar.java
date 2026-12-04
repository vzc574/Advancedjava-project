package et.epl.dto.players;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One bar of the form chart (inline SVG, no JavaScript): the rating of one match, oldest left.
 * x / y / height are SVG coordinates of a chart {@link #WIDTH} x {@link #HEIGHT}.
 */
public record FormBar(int x, int y, int height, BigDecimal rating, String opponent, LocalDateTime matchDate,
                      String colour) {

    /** First three letters of the opponent (label under the bar; the full name is the bar's tooltip). */
    public String opponentShort() {
        String o = opponent == null ? "" : opponent.replaceAll("[^\\p{L}]", "");
        return (o.length() > 3 ? o.substring(0, 3) : o).toUpperCase(java.util.Locale.ROOT);
    }

    /** Centre of the bar (labels). */
    public int centre() {
        return x + BAR / 2;
    }

    public static final int WIDTH = 400;
    public static final int HEIGHT = 120;
    public static final int BAR = 30;
    public static final int GAP = 10;

    /** Bars for ratings 1.0–10.0, the last one at the right end. */
    public static java.util.List<FormBar> of(java.util.List<PlayerStatRows.FormPoint> newestFirst) {
        java.util.List<PlayerStatRows.FormPoint> points = new java.util.ArrayList<>(newestFirst);
        java.util.Collections.reverse(points);
        java.util.List<FormBar> bars = new java.util.ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            BigDecimal r = points.get(i).rating();
            int h = Math.max(4, r.multiply(BigDecimal.valueOf(HEIGHT)).divide(BigDecimal.TEN, 0,
                    java.math.RoundingMode.HALF_UP).intValue());
            String colour = r.compareTo(new BigDecimal("7.0")) >= 0 ? "bar-good"
                    : r.compareTo(new BigDecimal("6.0")) >= 0 ? "bar-ok" : "bar-low";
            bars.add(new FormBar(i * (BAR + GAP), HEIGHT - h, h, r, points.get(i).opponent(), points.get(i).matchDate(),
                    colour));
        }
        return bars;
    }
}
