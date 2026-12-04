package et.epl.service;

import et.epl.entity.enums.Position;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Calculates a player's match rating (player_match_stats.calculated_rating).
 *
 * FORMULA (also written in migration_v2.sql):
 * <pre>
 *   start at 6.0
 *   + 1.0 per goal
 *   + 0.6 per assist
 *   + 0.2 per shot on target
 *   + 1.0 clean sheet      - only goalkeepers (GK) and defenders (DEF), only with 60+ minutes played
 *   + 0.3 per save         - only goalkeepers
 *   - 0.5 per yellow card
 *   - 2.0 red card
 *   - 1.0 per own goal
 *   + 0.3 if the team won, - 0.3 if the team lost (a draw changes nothing)
 *   less than 20 minutes played  ->  no rating (null)
 *   the result is limited to 1.0 .. 10.0 and rounded to one decimal (half up)
 * </pre>
 * All arithmetic uses BigDecimal, so 6.0 + 0.6 + 0.2 is exactly 6.8 (a double would give 6.799999...).
 */
@Component
public class RatingCalculator {

    public static final int MIN_MINUTES_FOR_RATING = 20;
    public static final int MIN_MINUTES_FOR_CLEAN_SHEET = 60;

    private static final BigDecimal BASE = new BigDecimal("6.0");
    private static final BigDecimal GOAL = new BigDecimal("1.0");
    private static final BigDecimal ASSIST = new BigDecimal("0.6");
    private static final BigDecimal SHOT_ON_TARGET = new BigDecimal("0.2");
    private static final BigDecimal CLEAN_SHEET = new BigDecimal("1.0");
    private static final BigDecimal SAVE = new BigDecimal("0.3");
    private static final BigDecimal YELLOW = new BigDecimal("-0.5");
    private static final BigDecimal RED = new BigDecimal("-2.0");
    private static final BigDecimal OWN_GOAL = new BigDecimal("-1.0");
    private static final BigDecimal WIN = new BigDecimal("0.3");
    private static final BigDecimal LOSS = new BigDecimal("-0.3");
    private static final BigDecimal MIN = new BigDecimal("1.0");
    private static final BigDecimal MAX = new BigDecimal("10.0");

    /** The result of the match for the player's team. */
    public enum MatchResult { WIN, DRAW, LOSS }

    /** Everything the formula needs about one player in one match. */
    public record MatchPerformance(
            Position position,
            int minutesPlayed,
            int goals,
            int assists,
            int shotsOnTarget,
            int saves,
            int ownGoals,
            int yellowCards,
            boolean redCard,
            boolean cleanSheet,
            MatchResult result) {
    }

    /**
     * @return the rating 1.0 - 10.0 with one decimal, or null if the player played less than 20 minutes
     */
    public BigDecimal calculate(MatchPerformance p) {
        if (p.minutesPlayed() < MIN_MINUTES_FOR_RATING) {
            return null;
        }
        BigDecimal rating = BASE
                .add(GOAL.multiply(BigDecimal.valueOf(p.goals())))
                .add(ASSIST.multiply(BigDecimal.valueOf(p.assists())))
                .add(SHOT_ON_TARGET.multiply(BigDecimal.valueOf(p.shotsOnTarget())))
                .add(YELLOW.multiply(BigDecimal.valueOf(p.yellowCards())))
                .add(OWN_GOAL.multiply(BigDecimal.valueOf(p.ownGoals())));

        boolean goalkeeper = p.position() == Position.GK;
        boolean defensive = goalkeeper || p.position() == Position.DEF;
        if (defensive && p.cleanSheet() && p.minutesPlayed() >= MIN_MINUTES_FOR_CLEAN_SHEET) {
            rating = rating.add(CLEAN_SHEET);
        }
        if (goalkeeper) {
            rating = rating.add(SAVE.multiply(BigDecimal.valueOf(p.saves())));
        }
        if (p.redCard()) {
            rating = rating.add(RED);
        }
        if (p.result() == MatchResult.WIN) {
            rating = rating.add(WIN);
        } else if (p.result() == MatchResult.LOSS) {
            rating = rating.add(LOSS);
        }

        if (rating.compareTo(MIN) < 0) {
            rating = MIN;
        } else if (rating.compareTo(MAX) > 0) {
            rating = MAX;
        }
        return rating.setScale(1, RoundingMode.HALF_UP);
    }

    /** WIN / DRAW / LOSS for one team from the final score. */
    public static MatchResult resultFor(int ownGoals, int opponentGoals) {
        if (ownGoals > opponentGoals) {
            return MatchResult.WIN;
        }
        return ownGoals == opponentGoals ? MatchResult.DRAW : MatchResult.LOSS;
    }
}
