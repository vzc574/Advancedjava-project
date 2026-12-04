package et.epl.controller;

import et.epl.security.CurrentUser;
import et.epl.security.RoleUrls;
import et.epl.service.AdminDashboardService;
import et.epl.service.DirectorDashboardService;
import et.epl.service.GovernmentDashboardService;
import et.epl.service.ManagerDashboardService;
import et.epl.service.PlayerDashboardService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The five dashboards. Each one gets ONE DTO from its service (templates never receive entities).
 * The club / player always comes from the logged-in user. Who may open which URL: SecurityConfig.
 */
@Controller
public class DashboardController {

    private final CurrentUser currentUser;
    private final PlayerDashboardService playerDashboard;
    private final ManagerDashboardService managerDashboard;
    private final DirectorDashboardService directorDashboard;
    private final AdminDashboardService adminDashboard;
    private final GovernmentDashboardService governmentDashboard;

    private final et.epl.service.PlayerProfileService profileService;

    public DashboardController(CurrentUser currentUser, PlayerDashboardService playerDashboard,
                               ManagerDashboardService managerDashboard, DirectorDashboardService directorDashboard,
                               AdminDashboardService adminDashboard, GovernmentDashboardService governmentDashboard,
                               et.epl.service.PlayerProfileService profileService) {
        this.profileService = profileService;
        this.currentUser = currentUser;
        this.playerDashboard = playerDashboard;
        this.managerDashboard = managerDashboard;
        this.directorDashboard = directorDashboard;
        this.adminDashboard = adminDashboard;
        this.governmentDashboard = governmentDashboard;
    }

    /** Sends every user to their own dashboard. */
    @GetMapping("/dashboard")
    public String myDashboard() {
        return "redirect:" + RoleUrls.dashboardFor(currentUser.role());
    }

    @GetMapping("/player/dashboard")
    public String playerDashboard(Model model) {
        model.addAttribute("d", playerDashboard.build(currentUser.playerId()));
        // Stage 13: overall rating card and the link to the public profile
        model.addAttribute("myCard", profileService.myCard(currentUser.playerId()));
        model.addAttribute("publicProfile", profileService.isPublic(currentUser.playerId()));
        return "player/player-dashboard";
    }

    @GetMapping("/manager/dashboard")
    public String managerDashboard(Model model) {
        model.addAttribute("d", managerDashboard.build(currentUser.clubId(), currentUser.id()));
        return "manager/manager-dashboard";
    }

    @GetMapping("/director/dashboard")
    public String directorDashboard(Model model) {
        model.addAttribute("d", directorDashboard.build(currentUser.clubId()));
        return "director/director-dashboard";
    }

    @GetMapping("/admin/dashboard")
    public String adminDashboard(Model model) {
        model.addAttribute("d", adminDashboard.build());
        return "admin/admin-dashboard";
    }

    @GetMapping("/government/dashboard")
    public String governmentDashboard(Model model) {
        model.addAttribute("d", governmentDashboard.build());
        return "government/gov-dashboard";
    }
}
