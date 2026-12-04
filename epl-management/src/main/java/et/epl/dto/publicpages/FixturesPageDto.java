package et.epl.dto.publicpages;

import et.epl.dto.FixtureRow;

import java.util.List;

/**
 * The /fixtures page. week and clubId are the active filters (null = all).
 * invalidParameters = the URL had a wrong value, so all fixtures of the current season are shown.
 */
public record FixturesPageDto(
        String season,
        List<String> seasons,
        List<Integer> weeks,
        Integer week,
        Integer clubId,
        List<ClubOption> clubs,
        List<WeekGroup> groups,
        Integer previousWeek,
        Integer nextWeek,
        boolean invalidParameters) {

    public record WeekGroup(int week, List<FixtureRow> fixtures) {
    }

    public record ClubOption(Integer id, String name) {
    }
}
