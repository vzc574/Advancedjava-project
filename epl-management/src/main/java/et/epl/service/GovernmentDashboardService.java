package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.dto.dashboard.GovernmentDashboardDto;
import et.epl.dto.dashboard.GovernmentDashboardDto.ClubFigures;
import et.epl.dto.dashboard.GovernmentDashboardDto.ClubRow;
import et.epl.repository.DashboardQueries;
import et.epl.service.RiskCalculator.RiskInput;
import et.epl.service.RiskCalculator.RiskLevel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** /government/dashboard: read-only oversight of every club for the current season. */
@Service
@Transactional(readOnly = true)
public class GovernmentDashboardService {

    private final DashboardQueries queries;
    private final RiskCalculator riskCalculator;
    private final AppProperties app;
    private final SettingsService settings;

    private final AlertService alertService;

    public GovernmentDashboardService(DashboardQueries queries, RiskCalculator riskCalculator, AppProperties app, SettingsService settings,
                                      AlertService alertService) {
        this.alertService = alertService;
        this.queries = queries;
        this.riskCalculator = riskCalculator;
        this.app = app;
        this.settings = settings;
    }

    public GovernmentDashboardDto build() {
        String season = settings.currentSeason();
        LocalDate from = settings.startOf(season);
        LocalDate to = settings.endExclusiveOf(season);
        BigDecimal large = app.risk().largeExpense();
        BigDecimal cash = app.risk().largeCash();

        java.util.Map<Integer, Long> highAlerts = alertService.unreviewedHighByClub();
        List<ClubRow> rows = new ArrayList<>();
        for (ClubFigures f : queries.clubFigures(season, from, to, large, cash)) {
            BigDecimal spentPercent = spentPercent(f.totalExpenses(), f.governmentFunding());
            rows.add(new ClubRow(f, f.totalIncome().subtract(f.totalExpenses()), spentPercent,
                    riskCalculator.assess(new RiskInput(f.playersUnpaid2Plus(), f.highRiskExpenses(), spentPercent,
                            f.openComplaints(), highAlerts.getOrDefault(f.clubId(), 0L)))));
        }
        // RED first, then YELLOW, then GREEN; inside a level the most unpaid wages first
        rows.sort(Comparator.comparing((ClubRow r) -> r.risk().level())
                .thenComparing((ClubRow r) -> r.figures().unpaidWages(), Comparator.reverseOrder())
                .thenComparing(r -> r.figures().clubName()));

        return new GovernmentDashboardDto(season, queries.leagueTotals(season, from, to, large, cash), List.copyOf(rows),
                count(rows, RiskLevel.RED), count(rows, RiskLevel.YELLOW), count(rows, RiskLevel.GREEN));
    }

    /** expenses / funding * 100, one decimal; null when there is no funding. */
    static BigDecimal spentPercent(BigDecimal spent, BigDecimal funding) {
        if (funding == null || funding.signum() <= 0) {
            return null;
        }
        return spent.multiply(BigDecimal.valueOf(100)).divide(funding, 1, RoundingMode.HALF_UP);
    }

    private static long count(List<ClubRow> rows, RiskLevel level) {
        return rows.stream().filter(r -> r.risk().level() == level).count();
    }
}
