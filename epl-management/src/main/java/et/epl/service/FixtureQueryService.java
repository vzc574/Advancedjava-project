package et.epl.service;

import et.epl.dto.FixtureRow;
import et.epl.dto.publicpages.FixturesPageDto;
import et.epl.dto.publicpages.FixturesPageDto.ClubOption;
import et.epl.dto.publicpages.FixturesPageDto.WeekGroup;
import et.epl.repository.ClubRepository;
import et.epl.repository.LeagueQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The public /fixtures page. The parameters come straight from the URL (?season=2026/27&week=3&club=2),
 * so they are read as text and checked here: anything invalid -> all fixtures of the current season.
 */
@Service
@Transactional(readOnly = true)
public class FixtureQueryService {

    private final LeagueQueries leagueQueries;
    private final ClubRepository clubRepository;
    private final SettingsService settings;
    private final Clock clock;

    public FixtureQueryService(LeagueQueries leagueQueries, ClubRepository clubRepository, SettingsService settings, Clock clock) {
        this.leagueQueries = leagueQueries;
        this.clubRepository = clubRepository;
        this.settings = settings;
        this.clock = clock;
    }

    public FixturesPageDto page(String seasonParam, String weekParam, String clubParam) {
        List<String> seasons = new ArrayList<>(leagueQueries.seasons());
        if (!seasons.contains(settings.currentSeason())) {
            seasons.add(0, settings.currentSeason());
        }
        List<ClubOption> clubs = clubRepository.findAllByOrderByNameAsc().stream()
                .map(c -> new ClubOption(c.getId(), c.getName())).toList();

        boolean invalid = false;
        String season = settings.currentSeason();
        if (notBlank(seasonParam)) {
            if (SettingsService.isSeason(seasonParam.trim()) && seasons.contains(seasonParam.trim())) {
                season = seasonParam.trim();
            } else {
                invalid = true;
            }
        }
        List<Integer> weeks = leagueQueries.weeks(season);
        Integer week = null;
        if (notBlank(weekParam)) {
            Integer w = parseInt(weekParam);
            if (w != null && weeks.contains(w)) {
                week = w;
            } else {
                invalid = true;
            }
        }
        Integer clubId = null;
        if (notBlank(clubParam)) {
            Integer c = parseInt(clubParam);
            if (c != null && clubs.stream().anyMatch(o -> o.id().equals(c))) {
                clubId = c;
            } else {
                invalid = true;
            }
        }

        if (invalid) {
            // a wrong value in the URL: show everything of the current season instead of an error page
            season = settings.currentSeason();
            weeks = leagueQueries.weeks(season);
            week = null;
            clubId = null;
        } else if (week == null && clubId == null) {
            // nothing chosen: open the current or next match week
            week = leagueQueries.currentOrNextWeek(season, LocalDateTime.now(clock));
        }

        Map<Integer, List<FixtureRow>> byWeek = new LinkedHashMap<>();
        for (FixtureRow f : leagueQueries.fixtures(season, week, clubId)) {
            byWeek.computeIfAbsent(f.week(), k -> new ArrayList<>()).add(f);
        }
        List<WeekGroup> groups = byWeek.entrySet().stream().map(e -> new WeekGroup(e.getKey(), List.copyOf(e.getValue()))).toList();

        Integer previous = null;
        Integer next = null;
        if (week != null) {
            int i = weeks.indexOf(week);
            previous = i > 0 ? weeks.get(i - 1) : null;
            next = i >= 0 && i < weeks.size() - 1 ? weeks.get(i + 1) : null;
        }
        return new FixturesPageDto(season, seasons, weeks, week, clubId, clubs, groups, previous, next, invalid);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static Integer parseInt(String s) {
        try {
            return Integer.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
