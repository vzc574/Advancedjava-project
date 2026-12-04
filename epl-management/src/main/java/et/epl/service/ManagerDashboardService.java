package et.epl.service;

import et.epl.dto.NamedCount;
import et.epl.dto.StandingRow;
import et.epl.dto.dashboard.ManagerDashboardDto;
import et.epl.entity.enums.Position;
import et.epl.repository.ClubRepository;
import et.epl.repository.DashboardQueries;
import et.epl.repository.LeagueQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** /manager/dashboard for the manager's own club. No wages: managers must not see them. */
@Service
@Transactional(readOnly = true)
public class ManagerDashboardService {

    private final DashboardQueries dashboardQueries;
    private final LeagueQueries leagueQueries;
    private final StandingsService standingsService;
    private final ClubRepository clubRepository;
    private final SettingsService settings;
    private final Clock clock;
    private final et.epl.repository.PerDiemRepository perDiemRepository;

    public ManagerDashboardService(DashboardQueries dashboardQueries, LeagueQueries leagueQueries,
                                   StandingsService standingsService, ClubRepository clubRepository,
                                   SettingsService settings, Clock clock, et.epl.repository.PerDiemRepository perDiemRepository) {
        this.dashboardQueries = dashboardQueries;
        this.leagueQueries = leagueQueries;
        this.standingsService = standingsService;
        this.clubRepository = clubRepository;
        this.settings = settings;
        this.clock = clock;
        this.perDiemRepository = perDiemRepository;
    }

    public ManagerDashboardDto build(Integer clubId, Integer userId) {
        String season = settings.currentSeason();

        // squad counts: MySQL groups by position and status, Java only puts the few numbers in order
        Map<Position, Long> byPosition = new EnumMap<>(Position.class);
        for (Position p : Position.values()) {
            byPosition.put(p, 0L);
        }
        long available = 0;
        long injured = 0;
        long suspended = 0;
        for (Object[] row : dashboardQueries.squadCounts(clubId)) {
            long n = (Long) row[2];
            byPosition.merge(Position.valueOf((String) row[0]), n, Long::sum);
            switch ((String) row[1]) {
                case "ACTIVE" -> available += n;
                case "INJURED" -> injured += n;
                default -> suspended += n;
            }
        }
        List<NamedCount> positions = new ArrayList<>();
        long positionMax = 0;
        for (Map.Entry<Position, Long> e : byPosition.entrySet()) {
            positions.add(new NamedCount(e.getKey().name(), e.getValue()));
            positionMax = Math.max(positionMax, e.getValue());
        }

        List<StandingRow> table = standingsService.table(season);
        Object[] perDiems = perDiemRepository.unpaidForClub(clubId, et.epl.entity.enums.PerDiemStatus.UNPAID).get(0);
        StandingRow ours = table.stream().filter(r -> r.clubId().equals(clubId)).findFirst().orElse(null);

        return new ManagerDashboardDto(
                clubRepository.findById(clubId).map(c -> c.getName()).orElse("-"),
                season,
                available + injured + suspended,
                positions,
                positionMax,
                available, injured, suspended,
                dashboardQueries.injuredPlayers(clubId),
                dashboardQueries.suspendedPlayers(clubId),
                dashboardQueries.contractsEnding(clubId, LocalDate.now(clock), 90, false),
                leagueQueries.nextFixturesOfClub(clubId, LocalDateTime.now(clock), 3).stream()
                        .map(f -> ClubMatches.of(f, clubId)).toList(),
                leagueQueries.lastResultsOfClub(clubId, 5).stream().map(f -> ClubMatches.of(f, clubId)).toList(),
                ours,
                table.size(),
                standingsService.clubTopScorers(season, clubId, 5),
                dashboardQueries.bestRated(clubId, season, 3, 5),
                dashboardQueries.lowStock(clubId),
                dashboardQueries.requestCounts(userId),
                ((Number) perDiems[0]).longValue(), (java.math.BigDecimal) perDiems[1]);
    }
}
