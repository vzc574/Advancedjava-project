package et.epl.controller;

import et.epl.service.Msg;

import et.epl.service.SettingsService;
import et.epl.config.AppProperties;
import et.epl.dto.ManualBanForm;
import et.epl.entity.enums.PlayerStatus;
import et.epl.repository.ClubRepository;
import et.epl.repository.PlayerRepository;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.DisciplineService;
import et.epl.service.FixtureService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/** admin/discipline: suspended players, yellow-card counts, the full history, manual bans and reductions. */
@Controller
@RequestMapping("/admin/discipline")
public class AdminDisciplineController {

    private final DisciplineService disciplineService;
    private final FixtureService fixtureService;
    private final ClubRepository clubRepository;
    private final PlayerRepository playerRepository;
    private final CurrentUser currentUser;
    private final AppProperties app;
    private final SettingsService settings;

    public AdminDisciplineController(DisciplineService disciplineService, FixtureService fixtureService,
                                     ClubRepository clubRepository, PlayerRepository playerRepository,
                                     CurrentUser currentUser, AppProperties app, SettingsService settings) {
        this.disciplineService = disciplineService;
        this.fixtureService = fixtureService;
        this.clubRepository = clubRepository;
        this.playerRepository = playerRepository;
        this.currentUser = currentUser;
        this.app = app;
        this.settings = settings;
    }

    @GetMapping
    public String page(@RequestParam(required = false) String season, @RequestParam(required = false) Integer club,
                       @RequestParam(required = false) String kind, Model model) {
        String s = season == null || season.isBlank() ? settings.currentSeason() : season.trim();
        model.addAttribute("suspended", disciplineService.suspended());
        model.addAttribute("yellows", disciplineService.yellowCounts(s));
        model.addAttribute("history", disciplineService.history(s, club, kind));
        model.addAttribute("seasons", fixtureService.seasons());
        model.addAttribute("clubs", clubRepository.findAllByOrderByNameAsc());
        model.addAttribute("fSeason", s);
        model.addAttribute("fClub", club);
        model.addAttribute("fKind", kind);
        model.addAttribute("yellowsPerBan", app.discipline().yellowsPerBan());
        model.addAttribute("players", playerRepository.findWithClubByStatusIn(
                List.of(PlayerStatus.ACTIVE, PlayerStatus.SUSPENDED, PlayerStatus.INJURED)));
        if (!model.containsAttribute("banForm")) {
            model.addAttribute("banForm", new ManualBanForm());
        }
        if (!model.containsAttribute("reduceForm")) {
            model.addAttribute("reduceForm", new ManualBanForm());
        }
        return "admin/discipline";
    }

    @PostMapping("/ban")
    public String ban(@Valid @ModelAttribute("banForm") ManualBanForm form, BindingResult errors,
                      HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "banForm", form, errors);
            return "redirect:/admin/discipline#manual";
        }
        try {
            var d = disciplineService.addManualBan(form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminDiscipline.extraBanOfMatchEs", form.getMatches(), d.getPlayer().getFirstName(), d.getPlayer().getLastName()));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "banForm", form, e.getMessage());
        }
        return "redirect:/admin/discipline#manual";
    }

    @PostMapping("/reduce")
    public String reduce(@Valid @ModelAttribute("reduceForm") ManualBanForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.adminDiscipline.reduce", Flash.firstError(errors)));
            return "redirect:/admin/discipline";
        }
        try {
            var d = disciplineService.reduceBan(form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminDiscipline.banOfReducedByMatch", d.getPlayer().getFirstName(), d.getPlayer().getLastName(), form.getMatches()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/discipline";
    }
}
