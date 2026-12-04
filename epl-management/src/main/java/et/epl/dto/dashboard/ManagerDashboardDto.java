package et.epl.dto.dashboard;

import et.epl.dto.ClubMatch;
import et.epl.dto.ContractEnding;
import et.epl.dto.NamedCount;
import et.epl.dto.StandingRow;
import et.epl.dto.TopScorerRow;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Everything on /manager/dashboard. No wages anywhere: managers do not see them. */
public record ManagerDashboardDto(
        String clubName,
        String season,
        long squadSize,
        List<NamedCount> byPosition,
        long positionMax,
        long available,
        long injured,
        long suspended,
        List<InjuredPlayer> injuredPlayers,
        List<SuspendedPlayer> suspendedPlayers,
        List<ContractEnding> contractsEnding,
        List<ClubMatch> nextFixtures,
        List<ClubMatch> lastResults,
        StandingRow leaguePosition,
        int clubsInLeague,
        List<TopScorerRow> topScorers,
        List<RatedPlayer> bestRated,
        List<LowStockItem> lowStock,
        RequestCounts myRequests,
        long unpaidPerDiems,
        BigDecimal unpaidPerDiemAmount) {

    public record InjuredPlayer(String name, String injury, LocalDate expectedReturn) {
    }

    public record SuspendedPlayer(String name, int matchesLeft) {
    }

    public record RatedPlayer(String name, long appearances, BigDecimal averageRating) {
    }

    public record LowStockItem(String itemName, String category, int quantity, int minQuantity) {
    }

    public record RequestCounts(long pending, long approved, long rejected, long paid) {
    }
}
