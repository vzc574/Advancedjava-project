package et.epl.controller;

import et.epl.dto.RefereeAssignmentForm;
import et.epl.dto.RefereeFeeForm;
import et.epl.dto.RefereeRatingForm;
import et.epl.entity.Fixture;
import et.epl.entity.RefereeAssignment;
import et.epl.entity.enums.AssignmentRole;
import et.epl.entity.enums.FixtureStatus;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.SettingsService;
import et.epl.service.referee.RefereeAssignmentService;
import et.epl.service.referee.RefereeService;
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

import java.util.Map;

/**
 * Stage 16A, admin/referee-assignments: officials of the upcoming fixtures (suggestion with the reasons why referees are
 * not eligible, change, confirm), declined officials to replace, unpaid fees, ratings of played matches.
 */
@Controller
@RequestMapping("/admin/referee-assignments")
public class AdminRefereeAssignmentController {

    private final RefereeAssignmentService assignmentService;
    private final RefereeService refereeService;
    private final SettingsService settings;
    private final CurrentUser currentUser;

    public AdminRefereeAssignmentController(RefereeAssignmentService assignmentService, RefereeService refereeService,
                                            SettingsService settings, CurrentUser currentUser) {
        this.assignmentService = assignmentService;
        this.refereeService = refereeService;
        this.settings = settings;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("rows", assignmentService.upcoming(40));
        model.addAttribute("declines", assignmentService.openDeclines());
        model.addAttribute("fees", assignmentService.unpaidFees());
        model.addAttribute("played", assignmentService.playedFixtures(settings.currentSeason()).stream().limit(20).toList());
        model.addAttribute("roles", RefereeAssignmentService.ROLES);
        model.addAttribute("publishHours", settings.refereePublishHours());
        return "admin/referee-assignments";
    }

    @GetMapping("/{fixtureId}")
    public String fixture(@PathVariable Integer fixtureId, Model model) {
        Fixture f = assignmentService.fixture(fixtureId);
        Map<AssignmentRole, RefereeAssignment> active = assignmentService.active(fixtureId);
        boolean editable = f.getStatus() == FixtureStatus.SCHEDULED && f.getMatchDate().isAfter(assignmentService.now());
        model.addAttribute("f", f);
        model.addAttribute("active", active);
        model.addAttribute("roles", RefereeAssignmentService.ROLES);
        model.addAttribute("editable", editable);
        model.addAttribute("history", assignmentService.history(fixtureId));
        model.addAttribute("published", assignmentService.isPublic(f, assignmentService.now()));
        model.addAttribute("publishAt", assignmentService.publishTime(f));
        if (editable) {
            model.addAttribute("candidates", assignmentService.candidates(fixtureId));
            model.addAttribute("bigMatch", assignmentService.isBigMatch(fixtureId));
        }
        if (!model.containsAttribute("assignmentForm")) {
            RefereeAssignmentForm form = new RefereeAssignmentForm();
            form.setMain(id(active.get(AssignmentRole.MAIN)));
            form.setAssistant1(id(active.get(AssignmentRole.ASSISTANT_1)));
            form.setAssistant2(id(active.get(AssignmentRole.ASSISTANT_2)));
            form.setFourth(id(active.get(AssignmentRole.FOURTH)));
            model.addAttribute("assignmentForm", form);
        }
        if (f.getStatus() == FixtureStatus.PLAYED) {
            model.addAttribute("ratings", refereeService.ratingsOf(fixtureId));
            if (!model.containsAttribute("ratingForm")) {
                model.addAttribute("ratingForm", new RefereeRatingForm());
            }
        }
        return "admin/referee-assignment";
    }

    private static Integer id(RefereeAssignment a) {
        return a == null ? null : a.getReferee().getId();
    }

    /** Fills the form with the suggestion (nothing is saved until the admin clicks Save). */
    @PostMapping("/{fixtureId}/suggest")
    public String suggest(@PathVariable Integer fixtureId, RedirectAttributes ra) {
        try {
            Map<AssignmentRole, Integer> s = assignmentService.suggest(fixtureId);
            RefereeAssignmentForm form = new RefereeAssignmentForm();
            form.setMain(s.get(AssignmentRole.MAIN));
            form.setAssistant1(s.get(AssignmentRole.ASSISTANT_1));
            form.setAssistant2(s.get(AssignmentRole.ASSISTANT_2));
            form.setFourth(s.get(AssignmentRole.FOURTH));
            ra.addFlashAttribute("assignmentForm", form);
            if (s.containsValue(null)) {
                Flash.warning(ra, Msg.t("assignments.flash.suggestIncomplete"));
            } else {
                Flash.success(ra, Msg.t("assignments.flash.suggested"));
            }
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/referee-assignments/" + fixtureId + "#officials";
    }

    @PostMapping("/{fixtureId}")
    public String save(@PathVariable Integer fixtureId, @Valid @ModelAttribute("assignmentForm") RefereeAssignmentForm form,
                       BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "assignmentForm", form, errors);
            Flash.error(ra, Msg.t("error.referee.fourDifferent"));
            return "redirect:/admin/referee-assignments/" + fixtureId + "#officials";
        }
        try {
            RefereeAssignmentService.SaveResult r = assignmentService.assign(currentUser.get(), fixtureId, form, request.getRemoteAddr());
            Flash.success(ra, r.changed() == 0 ? Msg.t("assignments.flash.unchanged") : Msg.t("assignments.flash.saved", r.changed()));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "assignmentForm", form, e.getMessage());
        }
        return "redirect:/admin/referee-assignments/" + fixtureId + "#officials";
    }

    @PostMapping("/fees/{assignmentId}")
    public String feePaid(@PathVariable Integer assignmentId, @Valid @ModelAttribute RefereeFeeForm form, BindingResult errors,
                          HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/admin/referee-assignments#fees";
        }
        try {
            assignmentService.markFeePaid(currentUser.get(), assignmentId, form.getReference(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("assignments.flash.feePaid"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/referee-assignments#fees";
    }

    @PostMapping("/{fixtureId}/ratings")
    public String rate(@PathVariable Integer fixtureId, @Valid @ModelAttribute("ratingForm") RefereeRatingForm form,
                       BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/admin/referee-assignments/" + fixtureId + "#ratings";
        }
        try {
            refereeService.rate(currentUser.get(), fixtureId, form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("assignments.flash.rated"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/referee-assignments/" + fixtureId + "#ratings";
    }
}
