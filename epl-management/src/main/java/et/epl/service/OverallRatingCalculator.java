package et.epl.service;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The overall rating of a player (Stage 13):
 * <pre>
 *   overall = 50 % form (average of the last 10 rated matches)
 *           + 30 % current season average
 *           + 20 % career average
 * </pre>
 * <ul>
 *   <li>Fewer than {@link #MIN_RATED_MATCHES} rated matches in the whole career: no overall (null, "Not enough matches").</li>
 *   <li>A missing part (e.g. no match yet this season) is left out and the other weights count proportionally
 *       (form 50 + career 20 → 5/7 and 2/7).</li>
 *   <li>One decimal (half up), always between 1.0 and 10.0.</li>
 * </ul>
 * A rating of a match is the adjusted rating when the admin set one, otherwise the calculated rating; the averages
 * come from MySQL (v_player_form and aggregates), never from match lists loaded into Java.
 */
@Component
public class OverallRatingCalculator {

    public static final int MIN_RATED_MATCHES = 5;
    private static final BigDecimal FORM_WEIGHT = new BigDecimal("50");
    private static final BigDecimal SEASON_WEIGHT = new BigDecimal("30");
    private static final BigDecimal CAREER_WEIGHT = new BigDecimal("20");
    private static final BigDecimal MIN = new BigDecimal("1.0");
    private static final BigDecimal MAX = new BigDecimal("10.0");

    /** Card colour of an overall rating. */
    public enum Tier {
        BRONZE, SILVER, GOLD, ELITE
    }

    /** The averages of one player; any average may be null. */
    public record Inputs(BigDecimal formAverage, BigDecimal seasonAverage, BigDecimal careerAverage, long ratedMatches) {
    }

    /** The overall rating, or null when the player has fewer than 5 rated matches. */
    public BigDecimal overall(Inputs in) {
        if (in == null || in.ratedMatches() < MIN_RATED_MATCHES) {
            return null;
        }
        BigDecimal sum = BigDecimal.ZERO;
        BigDecimal weights = BigDecimal.ZERO;
        if (in.formAverage() != null) {
            sum = sum.add(in.formAverage().multiply(FORM_WEIGHT));
            weights = weights.add(FORM_WEIGHT);
        }
        if (in.seasonAverage() != null) {
            sum = sum.add(in.seasonAverage().multiply(SEASON_WEIGHT));
            weights = weights.add(SEASON_WEIGHT);
        }
        if (in.careerAverage() != null) {
            sum = sum.add(in.careerAverage().multiply(CAREER_WEIGHT));
            weights = weights.add(CAREER_WEIGHT);
        }
        if (weights.signum() == 0) {
            return null;
        }
        BigDecimal overall = sum.divide(weights, 1, RoundingMode.HALF_UP);
        return overall.max(MIN).min(MAX);
    }

    public BigDecimal overall(BigDecimal form, BigDecimal season, BigDecimal career, long ratedMatches) {
        return overall(new Inputs(form, season, career, ratedMatches));
    }

    /** BRONZE below 6.0, SILVER 6.0–6.9, GOLD 7.0–7.9, ELITE 8.0 and more; null without an overall. */
    public Tier tier(BigDecimal overall) {
        if (overall == null) {
            return null;
        }
        if (overall.compareTo(new BigDecimal("8.0")) >= 0) {
            return Tier.ELITE;
        }
        if (overall.compareTo(new BigDecimal("7.0")) >= 0) {
            return Tier.GOLD;
        }
        if (overall.compareTo(new BigDecimal("6.0")) >= 0) {
            return Tier.SILVER;
        }
        return Tier.BRONZE;
    }
}
