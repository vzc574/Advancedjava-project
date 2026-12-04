package et.epl.service;

import et.epl.dto.StandingRow;
import et.epl.repository.LeagueQueries.ClubScore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Pure league-table logic (no database), so it is easy to test.
 * Order: points, then goal difference, then goals for (all high to low), then club name (A-Z).
 */
public final class StandingsCalculator {

    public static final Comparator<StandingRow> ORDER = Comparator
            .comparingInt(StandingRow::points).reversed()
            .thenComparing(Comparator.comparingInt(StandingRow::goalDifference).reversed())
            .thenComparing(Comparator.comparingInt(StandingRow::goalsFor).reversed())
            .thenComparing(r -> r.clubName().toLowerCase(Locale.ROOT));

    private StandingsCalculator() {
    }

    /** Sorts the rows and numbers them 1, 2, 3 ... */
    public static List<StandingRow> sortAndRank(List<StandingRow> rows) {
        List<StandingRow> sorted = new ArrayList<>(rows);
        sorted.sort(ORDER);
        List<StandingRow> ranked = new ArrayList<>(sorted.size());
        for (int i = 0; i < sorted.size(); i++) {
            ranked.add(sorted.get(i).withPosition(i + 1));
        }
        return ranked;
    }

    /** W / D / L of one match from the club's point of view. */
    public static String result(int goalsFor, int goalsAgainst) {
        if (goalsFor > goalsAgainst) {
            return "W";
        }
        return goalsFor == goalsAgainst ? "D" : "L";
    }

    /** The form: the last 5 results, newest first, e.g. [W, W, D, L, W]. The input may be in any order. */
    public static List<String> form(List<ClubScore> scores) {
        return scores.stream()
                .sorted(Comparator.comparing(ClubScore::matchDate).reversed())
                .limit(5)
                .map(s -> result(s.goalsFor(), s.goalsAgainst()))
                .toList();
    }
}
