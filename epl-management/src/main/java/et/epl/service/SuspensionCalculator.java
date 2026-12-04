package et.epl.service;

import et.epl.config.AppProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The suspension rules (limits in application.properties, app.discipline.*):
 * <pre>
 *   every 5th yellow card of the same season  -> 1-match ban   (5th, 10th, 15th ...)
 *   direct red card                           -> 1-match ban
 *   second yellow card in one match (= red)   -> 1-match ban
 *   manual ban / reduction by the admin       -> +N / -N matches
 * </pre>
 * A ban is served in the club's PLAYED matches AFTER the match of the card. Several bans are served one after the other:
 * remaining = bans not yet served after walking through the club's played matches in time order.
 * (With one ban this is exactly "suspension matches - number of the club's played matches after the card's match".)
 */
@Component
public class SuspensionCalculator {

    private final AppProperties.Discipline rules;

    @Autowired
    public SuspensionCalculator(AppProperties app) {
        this(app.discipline());
    }

    public SuspensionCalculator(AppProperties.Discipline rules) {
        this.rules = rules;
    }

    public int directRedBan() {
        return rules.redCardBan();
    }

    public int secondYellowBan() {
        return rules.secondYellowBan();
    }

    /** Ban for the n-th yellow card of a season (n starts at 1): only every 5th (10th, 15th ...) gives a ban. */
    public int yellowBan(int seasonYellowNumber) {
        return seasonYellowNumber > 0 && seasonYellowNumber % rules.yellowsPerBan() == 0 ? rules.yellowBanMatches() : 0;
    }

    /** True when the next yellow card gives a ban (e.g. 4 yellows -> "1 more = ban"). */
    public boolean oneMoreYellowIsBan(long seasonYellows) {
        return (seasonYellows + 1) % rules.yellowsPerBan() == 0;
    }

    public int yellowsPerBan() {
        return rules.yellowsPerBan();
    }

    /** A point in time of the league: a match (date, then id for two matches at the same time). */
    public record MatchKey(LocalDateTime date, int fixtureId) implements Comparable<MatchKey> {
        private static final Comparator<MatchKey> ORDER =
                Comparator.comparing(MatchKey::date).thenComparingInt(MatchKey::fixtureId);

        @Override
        public int compareTo(MatchKey other) {
            return ORDER.compare(this, other);
        }
    }

    /** A ban (or a reduction, negative) given in / after the match 'at'. */
    public record Ban(MatchKey at, int matches) {
    }

    /**
     * Matches of the ban still to serve.
     *
     * @param clubPlayedMatches the PLAYED matches of the player's club (any order)
     * @param bans              every ban and reduction of the player (any order); 0-match records may be included
     */
    public static int remaining(List<MatchKey> clubPlayedMatches, List<Ban> bans) {
        List<MatchKey> matches = new ArrayList<>(clubPlayedMatches);
        matches.sort(null);
        List<Ban> sorted = new ArrayList<>(bans);
        sorted.sort(Comparator.comparing(Ban::at));
        int owed = 0;
        int next = 0;
        for (MatchKey match : matches) {
            // bans given BEFORE this match count for it; a card IN this match is served from the next match on
            while (next < sorted.size() && sorted.get(next).at().compareTo(match) < 0) {
                owed = Math.max(0, owed + sorted.get(next).matches());
                next++;
            }
            if (owed > 0) {
                owed--;   // the player missed this match
            }
        }
        while (next < sorted.size()) {
            owed = Math.max(0, owed + sorted.get(next).matches());
            next++;
        }
        return owed;
    }
}
