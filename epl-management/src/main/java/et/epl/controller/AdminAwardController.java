package et.epl.controller;

import et.epl.dto.ReasonForm;
import et.epl.dto.players.AwardForm;
import et.epl.entity.enums.AwardType;
import et.epl.security.CurrentUser;
import et.epl.service.AwardService;
import et.epl.service.AwardSuggestionService;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.PlayerStatsService;
import et.epl.service.StatsHubService;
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
 * admin/awards (ADMIN): give a player award with suggestions (top scorer, player of the month, best goalkeeper,
 * young player) next to the form; "Use" fills the form, the admin confirms. Removing needs a reason.
 */
@Controller
@RequestMapping("/admin/awards")
public class AdminAwardController {

    private final AwardService awardService;
    private final AwardSuggestionService suggestionService;
    private final PlayerStatsService playerStats;
    private final StatsHubService statsHubService;
    private final CurrentUser currentUser;

    public AdminAwardController(AwardService awardService, AwardSuggestionService suggestionService,
                                PlayerStatsService playerStats, StatsHubService statsHubService, CurrentUser currentUser) {
        this.awardService = awardService;
        this.suggestionService = suggestionService;
        this.playerStats = playerStats;
        this.statsHubService = statsHubService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(@RequestParam(required = false) String season, @RequestParam(required = false) Integer month,
                       @RequestParam(required = false) AwardType award, @RequestParam(required = false) Integer playerId,
                       Model model) {
        String s = statsHubService.seasonOrCurrent(season);
        Integer m = month != null && month >= 1 && month <= 12 ? month : null;
        model.addAttribute("season", s);
        model.addAttribute("month", m);
        model.addAttribute("seasons", statsHubService.hub(s).seasons());
        model.addAttribute("suggestions", suggestionService.suggestions(s, m));
        model.addAttribute("awards", awardService.all());
        model.addAttribute("awardTypes", AwardType.values());
        model.addAttribute("players", playerStats.cards(null).stream()
                .sorted(java.util.Comparator.comparing(et.epl.dto.players.PlayerCard::lastName)
                        .thenComparing(et.epl.dto.players.PlayerCard::firstName)).toList());
        if (!model.containsAttribute("awardForm")) {
            AwardForm f = new AwardForm();
            f.setSeason(s);
            f.setAward(award);
            f.setPlayerId(playerId);
            f.setMonth(m);
            model.addAttribute("awardForm", f);
        }
        if (!model.containsAttribute("reasonForm")) {
            model.addAttribute("reasonForm", new ReasonForm());
        }
        return "admin/awards";
    }

    @PostMapping
    public String give(@Valid @ModelAttribute("awardForm") AwardForm form, BindingResult errors,
                       HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "awardForm", form, errors);
            return "redirect:/admin/awards";
        }
        try {
            var a = awardService.give(form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("awards.flash.given", Msg.orElse("enum.AwardType." + a.getAward(), a.getAward().name()),
                    a.getPlayer().getFirstName() + " " + a.getPlayer().getLastName(), a.getSeason()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
            ra.addFlashAttribute("awardForm", form);
        }
        return "redirect:/admin/awards?season=" + form.getSeason();
    }

    @PostMapping("/{id}/remove")
    public String remove(@PathVariable Integer id, @Valid @ModelAttribute ReasonForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/admin/awards";
        }
        try {
            awardService.remove(id, form.getReason(), currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("awards.flash.removed"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/awards";
    }
}
