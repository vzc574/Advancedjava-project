package et.epl.dto;

import java.time.LocalDateTime;

/**
 * A fixture seen from one club: opponent, home/away and (if played) the result W / D / L.
 */
public record ClubMatch(
        Integer fixtureId,
        Integer week,
        LocalDateTime matchDate,
        Integer opponentId,
        String opponentName,
        boolean home,
        String stadiumName,
        Integer goalsFor,
        Integer goalsAgainst,
        String result) {

    /** "2 - 1" from the club's point of view, or "-" if not played. */
    public String scoreText() {
        return goalsFor == null || goalsAgainst == null ? "-" : goalsFor + " - " + goalsAgainst;
    }
}
