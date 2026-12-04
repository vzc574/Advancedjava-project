package et.epl.dto.players;

import et.epl.dto.players.PlayerStatRows.CareerTotals;
import et.epl.dto.players.PlayerStatRows.SeasonLine;

import java.util.List;

/** /players/compare: two public players; each row says which side is better (1 = a, 2 = b, 0 = equal / not comparable). */
public record PlayerCompareDto(Side a, Side b, List<Row> seasonRows, List<Row> careerRows, List<PlayerCard> choices,
                               String currentSeason) {

    public record Side(PlayerCard card, SeasonLine season, CareerTotals career, List<FormBar> form) {
    }

    /** labelKey: messages key of the row; better: 1, 2 or 0. */
    public record Row(String labelKey, String a, String b, int better) {
    }
}
