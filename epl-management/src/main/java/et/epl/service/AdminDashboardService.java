package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.dto.NamedCount;
import et.epl.dto.StandingRow;
import et.epl.dto.dashboard.AdminDashboardDto;
import et.epl.repository.DashboardQueries;
import et.epl.repository.LeagueQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/** /admin/dashboard: the whole league. */
@Service
@Transactional(readOnly = true)
public class AdminDashboardService {

    private final DashboardQueries queries;
    private final LeagueQueries leagueQueries;
    private final StandingsService standingsService;
    private final AppProperties app;
    private final SettingsService settings;
    private final Clock clock;

    public AdminDashboardService(DashboardQueries queries, LeagueQueries leagueQueries, StandingsService standingsService,
                                 AppProperties app, SettingsService settings, Clock clock) {
        this.queries = queries;
        this.leagueQueries = leagueQueries;
        this.standingsService = standingsService;
        this.app = app;
        this.settings = settings;
        this.clock = clock;
    }

    public AdminDashboardDto build() {
        String season = settings.currentSeason();
        List<NamedCount> licences = queries.clubsByLicence();
        long licenceMax = licences.stream().mapToLong(NamedCount::count).max().orElse(0);
        List<StandingRow> table = standingsService.table(season);
        Integer week = leagueQueries.currentOrNextWeek(season, LocalDateTime.now(clock));
        List<AdminDashboardDto.ClubUnpaid> unpaid = queries.clubsMostUnpaid(5);
        BigDecimal unpaidMax = unpaid.stream().map(AdminDashboardDto.ClubUnpaid::amount).reduce(BigDecimal.ZERO, BigDecimal::max);

        return new AdminDashboardDto(
                season,
                queries.adminCards(settings.startOf(season), settings.endExclusiveOf(season), app.risk().largeExpense(),
                        app.risk().largeCash()),
                licences, licenceMax,
                table.subList(0, Math.min(5, table.size())),
                week,
                week == null ? List.of() : leagueQueries.fixtures(season, week, null),
                unpaid, unpaidMax,
                queries.latestAudit(15));
    }
}
