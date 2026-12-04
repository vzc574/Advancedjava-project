package et.epl.service;

import et.epl.dto.StandingRow;
import et.epl.dto.publicpages.ClubListItem;
import et.epl.dto.publicpages.ClubPageDto;
import et.epl.repository.LeagueQueries;
import et.epl.repository.PublicQueries;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * The public /clubs and /club/{id} pages (a basic version standing in for Stage 4, so the club links
 * on the fixtures and standings pages work). Public football information only.
 */
@Service
@Transactional(readOnly = true)
public class ClubPublicService {

    private final PublicQueries publicQueries;
    private final LeagueQueries leagueQueries;
    private final StandingsService standingsService;
    private final SettingsService settings;

    private final PlayerStatsService playerStats;
    private final TrophyService trophyService;

    public ClubPublicService(PublicQueries publicQueries, LeagueQueries leagueQueries, StandingsService standingsService,
                             SettingsService settings, PlayerStatsService playerStats, TrophyService trophyService) {
        this.playerStats = playerStats;
        this.trophyService = trophyService;
        this.publicQueries = publicQueries;
        this.leagueQueries = leagueQueries;
        this.standingsService = standingsService;
        this.settings = settings;
    }

    public List<ClubListItem> clubs() {
        return publicQueries.clubs();
    }

    /** One club; an unknown id gives the 404 page. */
    public ClubPageDto club(Integer id) {
        List<ClubListItem> found = publicQueries.club(id);
        if (found.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        String season = settings.currentSeason();
        // public player cards of this club (cached for all clubs; empty for a club without licence)
        List<et.epl.dto.players.PlayerCard> squadCards = playerStats.cards(null).stream().filter(p -> p.clubId() == id)
                .sorted(java.util.Comparator.comparing((et.epl.dto.players.PlayerCard p) -> List.of("GK", "DEF", "MID", "FWD").indexOf(p.position()))
                        .thenComparing(p -> p.shirtNumber() == null ? 999 : p.shirtNumber()).thenComparing(et.epl.dto.players.PlayerCard::lastName))
                .toList();
        Object[] extra = publicQueries.clubExtra(id).get(0);
        StandingRow standing = standingsService.table(season).stream().filter(r -> r.clubId().equals(id)).findFirst()
                .orElse(null);
        return new ClubPageDto(found.get(0), (String) extra[0], (String) extra[1], (Integer) extra[2], season, standing,
                publicQueries.squad(id), publicQueries.trophies(id), leagueQueries.fixtures(season, null, id),
                standingsService.clubTopScorers(season, id, 5), trophyService.cabinet(id), squadCards,
                squadCards.stream().filter(p -> p.seasonRating() != null && p.appearances() > 0)
                        .sorted(java.util.Comparator.comparing(et.epl.dto.players.PlayerCard::seasonRating).reversed()
                                .thenComparing(et.epl.dto.players.PlayerCard::lastName))
                        .limit(5).toList());
    }
}
