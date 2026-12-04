package et.epl.dto;

import java.util.List;

/** One line of the league table. form = last 5 results, newest first, e.g. [W, D, L]. */
public record StandingRow(
        int position,
        Integer clubId,
        String clubName,
        String logoUrl,
        int played,
        int won,
        int drawn,
        int lost,
        int goalsFor,
        int goalsAgainst,
        int goalDifference,
        int points,
        List<String> form) {

    public StandingRow withPosition(int newPosition) {
        return new StandingRow(newPosition, clubId, clubName, logoUrl, played, won, drawn, lost, goalsFor,
                goalsAgainst, goalDifference, points, form);
    }

    public StandingRow withForm(List<String> newForm) {
        return new StandingRow(position, clubId, clubName, logoUrl, played, won, drawn, lost, goalsFor,
                goalsAgainst, goalDifference, points, List.copyOf(newForm));
    }
}
