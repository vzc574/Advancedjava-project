package et.epl.controller;

import et.epl.dto.MatchReportForm;
import et.epl.dto.RefereeConflictForm;
import et.epl.dto.RefereeDeclineForm;
import et.epl.entity.enums.CardType;
import et.epl.repository.ClubRepository;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.referee.MatchReportService;
import et.epl.service.referee.RefereeAssignmentService;
import et.epl.service.referee.RefereeService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Stage 16A, the referee portal (role REFEREE): assignments (confirm / decline), past matches and fees, ratings
 * (when visible), conflicts of interest, and the match report of the MAIN referee.
 */
@Controller
@RequestMapping("/referee")
public class RefereePortalController {

    static final int CARD_ROWS = 10;

    private final RefereeService refereeService;
    private final RefereeAssignmentService assignmentService;
    private final MatchReportService reportService;
    private final ClubRepository clubRepository;
    private final CurrentUser currentUser;

    public RefereePortalController(RefereeService refereeService, RefereeAssignmentService assignmentService,
                                   MatchReportService reportService, ClubRepository clubRepository, CurrentUser currentUser) {
        this.refereeService = refereeService;
        this.assignmentService = assignmentService;
        this.reportService = reportService;
        this.clubRepository = clubRepository;
        this.currentUser = currentUser;
    }

    @GetMapping({"", "/dashboard"})
    public String dashboard(Model model) {
        RefereeService.Portal p = refereeService.portal(currentUser.id());
        model.addAttribute("p", p);
        model.addAttribute("reportable", reportService.reportable(p.referee(), p.past()));
        model.addAttribute("clubs", clubRepository.findAll(Sort.by("name")));
        if (!model.containsAttribute("conflictForm")) {
            model.addAttribute("conflictForm", new RefereeConflictForm());
        }
        if (!model.containsAttribute("declineForm")) {
            model.addAttribute("declineForm", new RefereeDeclineForm());
        }
        return "referee/dashboard";
    }

    @PostMapping("/assignments/{id}/confirm")
    public String confirm(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            assignmentService.confirm(currentUser.get(), id, request.getRemoteAddr());
            Flash.success(ra, Msg.t("refereePortal.flash.confirmed"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/referee/dashboard#upcoming";
    }

    @PostMapping("/assignments/{id}/decline")
    public String decline(@PathVariable Integer id, @Valid @ModelAttribute RefereeDeclineForm form, BindingResult errors,
                          HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/referee/dashboard#upcoming";
        }
        try {
            assignmentService.decline(currentUser.get(), id, form.getReason(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("refereePortal.flash.declined"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/referee/dashboard#upcoming";
    }

    @PostMapping("/conflicts")
    public String declare(@Valid @ModelAttribute("conflictForm") RefereeConflictForm form, BindingResult errors,
                          HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "conflictForm", form, errors);
            return "redirect:/referee/dashboard#conflicts";
        }
        try {
            refereeService.declareConflict(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("referees.flash.conflictAdded"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "conflictForm", form, e.getMessage());
        }
        return "redirect:/referee/dashboard#conflicts";
    }

    @GetMapping("/match-report/{fixtureId}")
    public String reportPage(@PathVariable Integer fixtureId, Model model, RedirectAttributes ra) {
        try {
            model.addAttribute("r", reportService.page(currentUser.get(), fixtureId));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
            return "redirect:/referee/dashboard#past";
        }
        if (!model.containsAttribute("reportForm")) {
            model.addAttribute("reportForm", new MatchReportForm());
        }
        MatchReportForm form = (MatchReportForm) model.getAttribute("reportForm");
        while (form.getCards().size() < CARD_ROWS) {
            form.getCards().add(new MatchReportForm.CardRow());
        }
        model.addAttribute("cardTypes", CardType.values());
        return "referee/match-report";
    }

    @PostMapping("/match-report/{fixtureId}")
    public String submit(@PathVariable Integer fixtureId, @Valid @ModelAttribute("reportForm") MatchReportForm form,
                         BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "reportForm", form, errors);
            return "redirect:/referee/match-report/" + fixtureId;
        }
        try {
            reportService.submit(currentUser.get(), fixtureId, form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("refereePortal.flash.reportSent"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "reportForm", form, e.getMessage());
            return "redirect:/referee/match-report/" + fixtureId;
        }
        return "redirect:/referee/dashboard#past";
    }
}
