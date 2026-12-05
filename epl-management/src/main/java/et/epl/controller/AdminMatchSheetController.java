package et.epl.controller;

import et.epl.service.Msg;

import et.epl.config.AppProperties;
import et.epl.dto.MatchSheetForm;
import et.epl.dto.RatingAdjustForm;
import et.epl.entity.enums.CardType;
import et.epl.entity.enums.GoalType;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.MatchResultService;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.List;

/**
 * admin/match-sheet/{fixtureId}: enter or edit the result of a match, and adjust a player's rating.
 * All football rules are checked in MatchResultService; every error is shown in one list.
 */
@Controller
@RequestMapping("/admin/match-sheet")
public class AdminMatchSheetController {

    private static final int EMPTY_GOAL_ROWS = 4;
    private static final int EMPTY_CARD_ROWS = 4;

    private final MatchResultService resultService;
    private final CurrentUser currentUser;
    private final AppProperties app;
    private final et.epl.service.referee.MatchReportService matchReportService;

    public AdminMatchSheetController(MatchResultService resultService, CurrentUser currentUser, AppProperties app,
                                     et.epl.service.referee.MatchReportService matchReportService) {
        this.resultService = resultService;
        this.currentUser = currentUser;
        this.app = app;
        this.matchReportService = matchReportService;
    }

    @GetMapping("/{id}")
    public String page(@PathVariable Integer id, Model model) {
        MatchResultService.SheetView v = resultService.view(id);
        model.addAttribute("v", v);
        MatchSheetForm form = (MatchSheetForm) model.getAttribute("sheetForm");
        if (form == null) {
            form = resultService.form(v, EMPTY_GOAL_ROWS + (v.played() ? 0 : 2), EMPTY_CARD_ROWS);
            model.addAttribute("sheetForm", form);
        } else {
            MatchResultService.padRows(form, 2, 2);   // the form came back with errors: give some empty rows again
        }
        // all players of both squads for the goal / card dropdowns
        List<MatchResultService.SquadRow> everyone = new ArrayList<>(v.homeSquad());
        everyone.addAll(v.awaySquad());
        model.addAttribute("everyone", everyone);
        model.addAttribute("goalTypes", GoalType.values());
        model.addAttribute("cardTypes", CardType.values());
        model.addAttribute("maxSubs", app.match().maxSubstitutes());
        model.addAttribute("maxMinute", app.match().maxMinute());
        model.addAttribute("editDays", app.match().editDays());
        if (!model.containsAttribute("ratingForm")) {
            model.addAttribute("ratingForm", new RatingAdjustForm());
        }
        // Stage 16A: the MAIN referee's report next to the sheet, with the differences
        model.addAttribute("refReport", matchReportService.forSheet(id).orElse(null));
        return "admin/match-sheet";
    }

    @PostMapping("/{id}")
    public String save(@PathVariable Integer id, @Valid @ModelAttribute("sheetForm") MatchSheetForm form, BindingResult errors,
                       HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            ra.addFlashAttribute("sheetForm", form);
            ra.addFlashAttribute("sheetErrors", errors.getAllErrors().stream()
                    .map(e -> e.getDefaultMessage() == null ? "Invalid value" : e.getDefaultMessage()).distinct().toList());
            return "redirect:/admin/match-sheet/" + id;
        }
        try {
            MatchResultService.SaveResult r = resultService.save(id, form, currentUser.get(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminMatchSheet.goalSCardSStandings", (r.edited() ? "Result edited: " : "Result saved: "), r.fixture().getHomeClub().getName(), r.fixture().getHomeScore(), r.fixture().getAwayScore(), r.fixture().getAwayClub().getName(), r.goals(), r.cards()));
            if (!r.warnings().isEmpty()) {
                Flash.warning(ra, String.join(" ", r.warnings()));
            }
        } catch (MatchResultService.MatchSheetException e) {
            ra.addFlashAttribute("sheetForm", form);
            ra.addFlashAttribute("sheetErrors", e.getErrors());
        } catch (BusinessRuleException e) {
            ra.addFlashAttribute("sheetForm", form);
            ra.addFlashAttribute("sheetErrors", List.of(e.getMessage()));
        }
        return "redirect:/admin/match-sheet/" + id;
    }

    /** Stage 16A: the admin verifies the referee's report. */
    @PostMapping("/{id}/verify-report")
    public String verifyReport(@PathVariable Integer id, jakarta.servlet.http.HttpServletRequest request,
                               org.springframework.web.servlet.mvc.support.RedirectAttributes ra) {
        try {
            matchReportService.verify(currentUser.get(), id, request.getRemoteAddr());
            Flash.success(ra, et.epl.service.Msg.t("matchSheet.report.flash.verified"));
        } catch (et.epl.service.BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/match-sheet/" + id + "#refereeReport";
    }

    @PostMapping("/{id}/rating/{statId}")
    public String rating(@PathVariable Integer id, @PathVariable Integer statId,
                         @Valid @ModelAttribute("ratingForm") RatingAdjustForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.adminMatchSheet.rating", Flash.firstError(errors)));
            return "redirect:/admin/match-sheet/" + id + "#ratings";
        }
        try {
            resultService.adjustRating(statId, form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminMatchSheet.ratingAdjustedTo", form.getRating()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/match-sheet/" + id + "#ratings";
    }
}
