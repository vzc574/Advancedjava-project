package et.epl.dto.dashboard;

import et.epl.dto.AuditRow;
import et.epl.dto.FixtureRow;
import et.epl.dto.NamedCount;
import et.epl.dto.StandingRow;

import java.math.BigDecimal;
import java.util.List;

/** Everything on /admin/dashboard (whole league). matchWeek is null when the season has no fixtures. */
public record AdminDashboardDto(
        String season,
        Cards cards,
        List<NamedCount> licences,
        long licenceMax,
        List<StandingRow> top5,
        Integer matchWeek,
        List<FixtureRow> weekFixtures,
        List<ClubUnpaid> mostUnpaid,
        BigDecimal unpaidMax,
        List<AuditRow> audit) {

    public record Cards(
            long clubs,
            long activePlayers,
            long pendingRegistrations,
            long pendingTransfers,
            long openComplaints,
            BigDecimal unpaidWages,
            long highRiskExpenses) {
    }

    public record ClubUnpaid(Integer clubId, String clubName, BigDecimal amount, long players) {
    }
}
