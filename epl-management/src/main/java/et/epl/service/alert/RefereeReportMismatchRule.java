package et.epl.service.alert;

import et.epl.repository.RefereeQueries;
import et.epl.service.referee.MatchReportService;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Stage 16A: the referee's report and the admin's match sheet disagree (score or cards). HIGH. */
@Component
public class RefereeReportMismatchRule implements AlertRule {

    @Override
    public String code() {
        return "REFEREE_REPORT_MISMATCH";
    }

    @Override
    public String title() {
        return "Referee report and match sheet disagree";
    }

    @Override
    public List<Alert> evaluate(AlertData data) {
        List<Alert> alerts = new ArrayList<>();
        for (RefereeQueries.ReportVsSheet r : data.refereeReports()) {
            List<MatchReportService.Difference> diffs = MatchReportService.differences(r.sheetHome(), r.sheetAway(),
                    r.reportHome(), r.reportAway(), r.sheetCards(), r.reportCards());
            if (diffs.isEmpty()) {
                continue;
            }
            List<String> parts = new ArrayList<>();
            for (MatchReportService.Difference d : diffs) {
                parts.add(("SCORE".equals(d.kind()) ? "score" : d.player()) + ": sheet " + d.sheet() + ", report " + d.report());
            }
            alerts.add(new Alert(code() + ":fx" + r.fixtureId(), code(), title(), r.homeClubId(), r.homeClubName(), Severity.HIGH,
                    diffs.size() + " difference(s): " + r.match(), String.join("; ", parts) + ".",
                    null, r.matchDate().toLocalDate(), "/fixtures?club=" + r.homeClubId()));
        }
        return alerts;
    }
}
