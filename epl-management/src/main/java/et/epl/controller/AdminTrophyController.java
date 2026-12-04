package et.epl.controller;

import et.epl.dto.ReasonForm;
import et.epl.dto.players.ClubTrophyForm;
import et.epl.dto.players.TrophyForm;
import et.epl.entity.Trophy;
import et.epl.entity.enums.TrophyType;
import et.epl.repository.ClubRepository;
import et.epl.security.CurrentUser;
import et.epl.service.AwardSuggestionService;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.SettingsService;
import et.epl.service.StatsHubService;
import et.epl.service.TrophyService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * admin/trophies (ADMIN): create / edit trophies, assign a club trophy for a season (one winner per trophy and
 * season), remove a wrong one with a reason, and the champion suggestion from the final table.
 */
@Controller
@RequestMapping("/admin/trophies")
public class AdminTrophyController {

    private final TrophyService trophyService;
    private final AwardSuggestionService suggestionService;
    private final StatsHubService statsHubService;
    private final ClubRepository clubRepository;
    private final SettingsService settings;
    private final CurrentUser currentUser;

    public AdminTrophyController(TrophyService trophyService, AwardSuggestionService suggestionService,
                                 StatsHubService statsHubService, ClubRepository clubRepository,
                                 SettingsService settings, CurrentUser currentUser) {
        this.trophyService = trophyService;
        this.suggestionService = suggestionService;
        this.statsHubService = statsHubService;
        this.clubRepository = clubRepository;
        this.settings = settings;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(@RequestParam(required = false) Integer edit, @RequestParam(required = false) String season,
                       Model model) {
        String s = statsHubService.seasonOrCurrent(season);
        model.addAttribute("trophies", trophyService.trophies());
        model.addAttribute("wins", trophyService.wins());
        model.addAttribute("clubs", clubRepository.findAllByOrderByNameAsc());
        model.addAttribute("types", TrophyType.values());
        model.addAttribute("seasons", statsHubService.hub(s).seasons());
        model.addAttribute("season", s);
        model.addAttribute("champion", suggestionService.champion(s));
        Trophy league = trophyService.leagueTrophy();
        model.addAttribute("leagueTrophy", league);
        if (!model.containsAttribute("trophyForm")) {
            model.addAttribute("trophyForm", trophyService.form(edit));
        }
        if (!model.containsAttribute("assignForm")) {
            ClubTrophyForm f = new ClubTrophyForm();
            f.setSeason(s);
            model.addAttribute("assignForm", f);
        }
        if (!model.containsAttribute("reasonForm")) {
            model.addAttribute("reasonForm", new ReasonForm());
        }
        return "admin/trophies";
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("trophyForm") TrophyForm form, BindingResult errors,
                       HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "trophyForm", form, errors);
            return "redirect:/admin/trophies" + (form.getId() == null ? "" : "?edit=" + form.getId());
        }
        try {
            Trophy t = trophyService.save(form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("trophies.flash.saved", t.getName()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
            ra.addFlashAttribute("trophyForm", form);
        }
        return "redirect:/admin/trophies";
    }

    @PostMapping("/assign")
    public String assign(@Valid @ModelAttribute("assignForm") ClubTrophyForm form, BindingResult errors,
                        HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "assignForm", form, errors);
            return "redirect:/admin/trophies";
        }
        try {
            var ct = trophyService.assign(form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("trophies.flash.assigned", ct.getTrophy().getName(), ct.getClub().getName(), ct.getSeason()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
            ra.addFlashAttribute("assignForm", form);
        }
        return "redirect:/admin/trophies?season=" + form.getSeason();
    }

    @PostMapping("/wins/{id}/remove")
    public String remove(@PathVariable Integer id, @Valid @ModelAttribute ReasonForm form, BindingResult errors,
                        HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/admin/trophies";
        }
        try {
            trophyService.remove(id, form.getReason(), currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("trophies.flash.removed"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/trophies";
    }
}
