package et.epl.dto.publicpages;

import et.epl.dto.FixtureRow;
import et.epl.dto.StandingRow;
import et.epl.dto.TopScorerRow;

import java.math.BigDecimal;
import java.util.List;

/** Everything on the public home page "/". resultsWeek / nextWeek are null when there are none. */
public record HomeDto(
        String season,
        Integer resultsWeek,
        List<FixtureRow> latestResults,
        Integer nextWeek,
        List<FixtureRow> nextFixtures,
        List<StandingRow> table,
        List<TopScorerRow> topScorers,
        List<NewsCard> news,
        BigDecimal governmentFunding) {
}
