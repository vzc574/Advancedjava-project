package et.epl.dto.players;

import et.epl.dto.players.PlayerStatRows.AwardLine;
import et.epl.dto.players.PlayerStatRows.CareerLine;
import et.epl.dto.players.PlayerStatRows.CareerTotals;
import et.epl.dto.players.PlayerStatRows.ClubSpell;
import et.epl.dto.players.PlayerStatRows.FormPoint;
import et.epl.dto.players.PlayerStatRows.MatchLine;
import et.epl.dto.players.PlayerStatRows.ProfileExtra;
import et.epl.dto.players.PlayerStatRows.SeasonLine;
import et.epl.dto.players.PlayerStatRows.TransferLine;
import et.epl.dto.players.PlayerStatRows.TrophyWin;

import java.util.List;

/**
 * The public profile /players/{id}. The tab that is not shown has empty lists (only the open tab is loaded).
 * Contains NO wage, contract, national id, date of birth, complaint, per diem, injury, transfer fee or agent.
 */
public record PlayerProfileDto(PlayerCard card, ProfileExtra extra, String currentSeason, String tab, String season,
                               List<String> seasons, SeasonLine current, List<FormBar> form, List<MatchLine> matches,
                               List<CareerLine> career, CareerTotals totals, List<ClubSpell> spells,
                               List<TransferLine> transfers, List<AwardLine> awards, List<TrophyWin> trophies) {

    public static final List<String> TABS = List.of("overview", "matches", "career", "trophies");
}
