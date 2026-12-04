package et.epl.controller;

import et.epl.dto.players.PlayerFilter;
import et.epl.service.PlayerProfileService;
import et.epl.service.StatsHubService;
import et.epl.service.TrophyService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Public player pages (no login, Stage 13): /players, /players/{id}, /players/compare, /stats, /trophies.
 * Only public football data is shown (see PlayerProfileService); an unknown or non-public player gives 404.
 */
@Controller
public class PublicPlayerController {

    private final PlayerProfileService profileService;
    private final StatsHubService statsHubService;
    private final TrophyService trophyService;

    public PublicPlayerController(PlayerProfileService profileService, StatsHubService statsHubService,
                                  TrophyService trophyService) {
        this.profileService = profileService;
        this.statsHubService = statsHubService;
        this.trophyService = trophyService;
    }

    @GetMapping("/players")
    public String players(@ModelAttribute("f") PlayerFilter filter, Model model) {
        model.addAttribute("p", profileService.list(filter));
        model.addAttribute("sorts", PlayerFilter.SORTS);
        return "players/players";
    }

    @GetMapping("/players/compare")
    public String compare(@RequestParam(required = false) Integer a, @RequestParam(required = false) Integer b,
                          Model model) {
        model.addAttribute("c", profileService.compare(a, b));
        return "players/compare";
    }

    @GetMapping("/players/{id}")
    public String profile(@PathVariable Integer id, @RequestParam(required = false) String tab,
                          @RequestParam(required = false) String season, Model model) {
        model.addAttribute("p", profileService.profile(id, tab, season));
        return "players/profile";
    }

    @GetMapping("/stats")
    public String stats(@RequestParam(required = false) String season, Model model) {
        model.addAttribute("h", statsHubService.hub(statsHubService.seasonOrCurrent(season)));
        return "players/stats";
    }

    @GetMapping("/trophies")
    public String trophies(Model model) {
        model.addAttribute("t", trophyService.page());
        return "players/trophies";
    }
}
