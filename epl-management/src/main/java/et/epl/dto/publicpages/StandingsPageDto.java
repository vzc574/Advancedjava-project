package et.epl.dto.publicpages;

import et.epl.dto.StandingRow;
import et.epl.dto.TopScorerRow;

import java.util.List;

/** The /standings page. */
public record StandingsPageDto(String season, List<String> seasons, List<StandingRow> table, List<TopScorerRow> topScorers) {
}
