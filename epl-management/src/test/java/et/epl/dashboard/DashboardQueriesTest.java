package et.epl.dashboard;

import et.epl.dto.NamedCount;
import et.epl.dto.dashboard.AdminDashboardDto;
import et.epl.dto.dashboard.DirectorDashboardDto;
import et.epl.dto.dashboard.GovernmentDashboardDto;
import et.epl.dto.dashboard.ManagerDashboardDto;
import et.epl.dto.dashboard.PlayerDashboardDto;
import et.epl.service.AdminDashboardService;
import et.epl.service.DirectorDashboardService;
import et.epl.service.GovernmentDashboardService;
import et.epl.service.ManagerDashboardService;
import et.epl.service.PlayerDashboardService;
import et.epl.service.RiskCalculator.RiskLevel;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One aggregate per dashboard, checked against the sample data of schema.sql + migration_v2 + migration_v3
 * (season 2026/27 = 2026-09-01 .. 2027-06-30). The comments show how each expected value is made.
 */
@SpringBootTest
@Transactional
class DashboardQueriesTest {

    @Autowired PlayerDashboardService player;
    @Autowired ManagerDashboardService manager;
    @Autowired DirectorDashboardService director;
    @Autowired AdminDashboardService admin;
    @Autowired GovernmentDashboardService government;

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "expected " + expected + " but was " + actual);
    }

    @Test
    void playerSeasonStats() {
        PlayerDashboardDto d = player.build(1);                       // Abel Tesfaye
        assertEquals(2, d.stats().appearances());                     // fixtures 1 and 3
        assertEquals(4, d.stats().goals());                           // 2 + 2
        assertMoney("9.40", d.stats().averageRating());               // (9.1 + 9.7) / 2
        assertEquals(2, d.stats().awards());
        assertMoney("180000", d.amountOwed());                        // October 60,000 + November 120,000
        assertEquals(2, d.monthsUnpaid());
    }

    @Test
    void managerSquad() {
        ManagerDashboardDto d = manager.build(1, 5);                  // Saint George, manager1
        assertEquals(21, d.squadSize());                              // players 1-4 + 17 sample players of migration_v8 (7 is PENDING)
        assertEquals(1, d.injured());                                 // Henok
        // 1 + 3 sample goalkeepers of migration_v8 (positions cycle GK, DEF x4, MID x4, FWD x2, GK, DEF, MID)
        assertEquals(4, d.byPosition().stream().filter(p -> p.label().equals("GK")).mapToLong(NamedCount::count).sum());
        assertEquals(1, d.leaguePosition().position());               // 2 wins, 6 points
    }

    @Test
    void directorCards() {
        DirectorDashboardDto.Cards c = director.build(1).cards();
        assertMoney("25000000", c.governmentFunding());               // budget year 2026/27
        assertMoney("3250000", c.totalIncome());                      // 450,000 + 2,000,000 + 800,000 (15 July is before 1 Sep)
        assertMoney("275000", c.totalExpenses());                     // 180,000 PAID + 95,000 APPROVED
        assertEquals(1, c.pendingApprovals());
        assertMoney("270000", c.unpaidWages());                       // 180,000 (Abel) + 90,000 (Dawit)
        assertEquals(2, c.unpaidPlayers());
        assertEquals(0, c.highRiskExpenses());                        // the 500,000 CASH one was REJECTED
    }

    @Test
    void adminCards() {
        AdminDashboardDto.Cards c = admin.build().cards();
        assertEquals(5, c.clubs());
        assertEquals(79, c.activePlayers());                          // players 1, 2, 4, 5, 6 + 74 sample players of migration_v8
        assertEquals(1, c.pendingRegistrations());                    // player 7
        assertMoney("270000", c.unpaidWages());
    }

    @Test
    void governmentRiskAndTotals() {
        GovernmentDashboardDto d = government.build();
        assertMoney("77000000", d.totals().governmentFunding());      // 25M + 22M + 30M
        GovernmentDashboardDto.ClubRow first = d.clubs().get(0);
        assertEquals("Saint George", first.figures().clubName());     // the only club with a warning comes first
        assertEquals(RiskLevel.YELLOW, first.risk().level());        // Abel unpaid for 2 months
        assertEquals(1, first.figures().playersUnpaid2Plus());
        assertMoney("1.1", first.spentPercent());                     // 275,000 / 25,000,000
        assertTrue(d.clubs().stream().skip(1).allMatch(r -> r.risk().level() == RiskLevel.GREEN));
    }
}
