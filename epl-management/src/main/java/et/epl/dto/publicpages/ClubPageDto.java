package et.epl.dto.publicpages;

import et.epl.dto.FixtureRow;
import et.epl.dto.StandingRow;
import et.epl.dto.TopScorerRow;

import java.util.List;

/** The public /club/{id} page. Squad shows public football information only (no wages, no national ids). */
public record ClubPageDto(
        ClubListItem club,
        String president,
        String stadiumCity,
        Integer stadiumCapacity,
        String season,
        StandingRow standing,
        List<SquadPlayer> squad,
        List<TrophyLine> trophies,
        List<FixtureRow> fixtures,
        List<TopScorerRow> topScorers,
        // Stage 13: trophy cabinet, public squad cards with overall ratings, best rated this season
        List<et.epl.service.TrophyService.TrophyCabinet> cabinet,
        List<et.epl.dto.players.PlayerCard> squadCards,
        List<et.epl.dto.players.PlayerCard> bestRated) {

    public record SquadPlayer(String name, String position, Integer shirtNumber, String status, String photoUrl) {
    }

    public record TrophyLine(String trophy, String type, String season) {
    }
}
