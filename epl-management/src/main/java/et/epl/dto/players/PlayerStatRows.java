package et.epl.dto.players;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Rows read by {@link et.epl.repository.PlayerStatsQueries}. Only public football data: no wages, contracts,
 * national ids, dates of birth (only the age), injury descriptions, transfer fees or agents.
 */
public final class PlayerStatRows {

    private PlayerStatRows() {
    }

    /** A public player with this season's totals and the three averages of the overall rating. */
    public record CardRow(int id, String firstName, String lastName, String position, Integer shirtNumber,
                          String nationality, String photoUrl, String status, int age, int clubId, String clubName,
                          String clubLogo, long appearances, long goals, long assists, long cleanSheets, long saves,
                          BigDecimal seasonAverage, BigDecimal formAverage, BigDecimal careerAverage, long ratedMatches) {
    }

    /** Height, weight, foot and bio of a public player. */
    public record ProfileExtra(Integer heightCm, Integer weightKg, String preferredFoot, String bio) {
    }

    /** One season of one player (all clubs together). */
    public record SeasonLine(long appearances, long starts, long minutes, long goals, long assists, long yellowCards,
                             long redCards, long cleanSheets, long saves, BigDecimal averageRating) {
        public static SeasonLine empty() {
            return new SeasonLine(0, 0, 0, 0, 0, 0, 0, 0, 0, null);
        }
    }

    /** One of the last 10 rated matches (form chart). */
    public record FormPoint(int fixtureId, LocalDateTime matchDate, String opponent, BigDecimal rating) {
    }

    /** One match of the match log. */
    public record MatchLine(int fixtureId, LocalDateTime matchDate, String opponent, int opponentId, boolean home,
                            Integer goalsFor, Integer goalsAgainst, int minutes, int goals, int assists, int yellowCards,
                            boolean redCard, BigDecimal calculatedRating, BigDecimal adjustedRating) {
        /** W / D / L from the player's side, or null for a match without result. */
        public String result() {
            if (goalsFor == null || goalsAgainst == null) {
                return null;
            }
            return goalsFor > goalsAgainst ? "W" : goalsFor.equals(goalsAgainst) ? "D" : "L";
        }

        /** The rating shown: the admin's adjusted rating when set. */
        public BigDecimal rating() {
            return adjustedRating != null ? adjustedRating : calculatedRating;
        }
    }

    /** One season at one club (v_player_season_stats). */
    public record CareerLine(String season, int clubId, String clubName, long appearances, long starts, long minutes,
                             long goals, long assists, long yellowCards, long redCards, long cleanSheets,
                             BigDecimal averageRating) {
    }

    /** Career totals (v_player_career_stats). */
    public record CareerTotals(long seasons, long clubs, long appearances, long minutes, long goals, long assists,
                               long yellowCards, long redCards, long cleanSheets, BigDecimal averageRating) {
        public static CareerTotals empty() {
            return new CareerTotals(0, 0, 0, 0, 0, 0, 0, 0, 0, null);
        }
    }

    /** A spell at a club (player_club_history). */
    public record ClubSpell(int clubId, String clubName, LocalDate fromDate, LocalDate toDate) {
    }

    /** An approved transfer WITHOUT fee and agent. */
    public record TransferLine(LocalDate date, Integer fromClubId, String fromClub, int toClubId, String toClub) {
    }

    /** A player award. */
    public record AwardLine(int id, int playerId, String playerName, String award, String season, Integer month,
                            int clubId, String clubName, boolean publicProfile) {
    }

    /** A club trophy (with the club). */
    public record TrophyWin(int id, int trophyId, String trophyName, String trophyType, String season, int clubId,
                            String clubName, String clubLogo) {
    }

    /** A season row of the statistics hub (v_player_season_stats + position, public flag). */
    public record HubRow(int playerId, String playerName, String position, int clubId, String clubName, String clubLogo,
                         long appearances, long minutes, long goals, long assists, long yellowCards, long redCards,
                         long cleanSheets, BigDecimal averageRating, boolean publicProfile) {
    }

    /** One player's season over all clubs, for the award suggestions. */
    public record SeasonTotal(int playerId, String playerName, String position, int ageAtSeasonStart, int clubId,
                              String clubName, long appearances, long minutes, long goals, long cleanSheets,
                              BigDecimal averageRating) {
    }

    /** One player's matches in a calendar month, for PLAYER_OF_THE_MONTH. */
    public record MonthTotal(int playerId, String playerName, int clubId, String clubName, long matches,
                             BigDecimal averageRating) {
    }
}
