package et.epl.controller;

import et.epl.dto.publicpages.StandingsPageDto;
import et.epl.dto.publicpages.TransparencyDto;
import et.epl.service.ClubPublicService;
import et.epl.service.FixtureQueryService;
import et.epl.service.HomeService;
import et.epl.service.NewsService;
import et.epl.service.StandingsService;
import et.epl.service.TransparencyService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Public pages - no login needed (SecurityConfig permits these URLs).
 * Parameters are read as text and checked in the services, so a wrong value never gives an error page.
 */
@Controller
public class PublicController {

    private final et.epl.repository.TicketQueries ticketQueries;
    private final et.epl.service.referee.RefereeAssignmentService refereeAssignments;

    private final HomeService homeService;
    private final FixtureQueryService fixtureQueryService;
    private final StandingsService standingsService;
    private final TransparencyService transparencyService;
    private final NewsService newsService;
    private final ClubPublicService clubPublicService;
    private final et.epl.service.academy.AcademyService academyService;

    public PublicController(HomeService homeService, FixtureQueryService fixtureQueryService,
                            StandingsService standingsService, TransparencyService transparencyService,
                            NewsService newsService, ClubPublicService clubPublicService,
                            et.epl.repository.TicketQueries ticketQueries,
                            et.epl.service.referee.RefereeAssignmentService refereeAssignments,
                            et.epl.service.academy.AcademyService academyService) {
        this.academyService = academyService;
        this.ticketQueries = ticketQueries;
        this.refereeAssignments = refereeAssignments;
        this.homeService = homeService;
        this.fixtureQueryService = fixtureQueryService;
        this.standingsService = standingsService;
        this.transparencyService = transparencyService;
        this.newsService = newsService;
        this.clubPublicService = clubPublicService;
    }

    @GetMapping("/")
    public String home(Model model) {
        model.addAttribute("h", homeService.build());
        return "index";
    }

    @GetMapping("/fixtures")
    public String fixtures(@RequestParam(required = false) String season, @RequestParam(required = false) String week,
                           @RequestParam(required = false) String club, Model model) {
        var page = fixtureQueryService.page(season, week, club);
        model.addAttribute("p", page);
        // Stage 16A: match officials, only once published (24 h before kick-off by default)
        model.addAttribute("officials", refereeAssignments.publicOfficials(page.groups().stream()
                .flatMap(g -> g.fixtures().stream()).map(et.epl.dto.FixtureRow::id).toList()));
        return "fixtures";
    }

    @GetMapping("/standings")
    public String standings(@RequestParam(required = false) String season, Model model) {
        String s = transparencyService.seasonOrCurrent(season);
        model.addAttribute("p", new StandingsPageDto(s, transparencyService.seasons(), standingsService.table(s),
                standingsService.topScorers(s, 10)));
        return "standings";
    }

    @GetMapping("/transparency")
    public String transparency(@RequestParam(required = false) String season, Model model) {
        String s = transparencyService.seasonOrCurrent(season);
        model.addAttribute("t", transparencyService.forSeason(s));
        model.addAttribute("seasons", transparencyService.seasons());
        // Stage 15A: ticket revenue per fixture (totals only, no buyer data)
        model.addAttribute("ticketRevenue", ticketQueries.fixtures(null, s));
        return "transparency";
    }

    @GetMapping("/transparency.csv")
    public void transparencyCsv(@RequestParam(required = false) String season, HttpServletResponse response) throws IOException {
        TransparencyDto t = transparencyService.forSeason(transparencyService.seasonOrCurrent(season));
        response.setContentType("text/csv;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Content-Disposition",
                "attachment; filename=\"epl-transparency-" + t.season().replace('/', '-') + ".csv\"");
        transparencyService.writeCsv(t, response.getWriter());
    }

    @GetMapping("/news/{id}")
    public String news(@PathVariable Integer id, Model model) {
        model.addAttribute("n", newsService.publishedDetail(id));
        return "news-detail";
    }

    @GetMapping("/clubs")
    public String clubs(Model model) {
        model.addAttribute("clubs", clubPublicService.clubs());
        return "clubs";
    }

    @GetMapping("/club/{id}")
    public String club(@PathVariable Integer id, Model model) {
        model.addAttribute("c", clubPublicService.club(id));
        // Stage 17A: academy team count and youth results only - never a youth player's name
        model.addAttribute("academy", academyService.publicAcademy(id));
        return "club";
    }
}
