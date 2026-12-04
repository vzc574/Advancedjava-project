package et.epl.service;

import et.epl.dto.FixtureRow;
import et.epl.dto.StandingRow;
import et.epl.dto.publicpages.HomeDto;
import et.epl.repository.LeagueQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/** The public home page. Table, scorers and transparency come from cached services. */
@Service
@Transactional(readOnly = true)
public class HomeService {

    private final LeagueQueries leagueQueries;
    private final StandingsService standingsService;
    private final TransparencyService transparencyService;
    private final NewsService newsService;
    private final SettingsService settings;
    private final Clock clock;

    public HomeService(LeagueQueries leagueQueries, StandingsService standingsService,
                       TransparencyService transparencyService, NewsService newsService, SettingsService settings, Clock clock) {
        this.leagueQueries = leagueQueries;
        this.standingsService = standingsService;
        this.transparencyService = transparencyService;
        this.newsService = newsService;
        this.settings = settings;
        this.clock = clock;
    }

    public HomeDto build() {
        String season = settings.currentSeason();
        Integer resultsWeek = leagueQueries.lastPlayedWeek(season);
        List<FixtureRow> results = resultsWeek == null ? List.of()
                : leagueQueries.fixtures(season, resultsWeek, null).stream().filter(FixtureRow::isPlayed).toList();
        Integer nextWeek = leagueQueries.currentOrNextWeek(season, LocalDateTime.now(clock));
        List<FixtureRow> next = nextWeek == null ? List.of()
                : leagueQueries.fixtures(season, nextWeek, null).stream().filter(f -> !f.isPlayed()).toList();
        if (next.isEmpty()) {
            nextWeek = null;
        }
        List<StandingRow> table = standingsService.table(season);
        return new HomeDto(season, resultsWeek, results, nextWeek, next, table.subList(0, Math.min(6, table.size())),
                standingsService.topScorers(season, 5), newsService.latestPublished(6),
                transparencyService.forSeason(season).totals().governmentFunding());
    }
}
