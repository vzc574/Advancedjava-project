package et.epl.controller;

import et.epl.service.Msg;

import et.epl.service.SettingsService;
import et.epl.dto.PlayerDecisionForm;
import et.epl.dto.ReasonForm;
import et.epl.dto.TransferWindowForm;
import et.epl.entity.enums.TransferStatus;
import et.epl.repository.TransferRepository;
import et.epl.security.CurrentUser;
import et.epl.service.AgentService;
import et.epl.service.BusinessRuleException;
import et.epl.service.TransferApprovalService;
import et.epl.service.TransferService;
import et.epl.service.TransferWindowService;
import et.epl.config.AppProperties;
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

/**
 * admin/transfer-approvals: PENDING transfers with warnings (approve / reject), transfer windows, and the
 * decision of players without an account.
 */
@Controller
@RequestMapping("/admin")
public class AdminTransferController {

    private final TransferApprovalService approvalService;
    private final TransferService transferService;
    private final TransferWindowService windowService;
    private final AgentService agentService;
    private final TransferRepository transferRepository;
    private final CurrentUser currentUser;
    private final AppProperties app;
    private final SettingsService settings;
    private final java.time.Clock clock;

    public AdminTransferController(TransferApprovalService approvalService, TransferService transferService,
                                   TransferWindowService windowService, AgentService agentService,
                                   TransferRepository transferRepository, CurrentUser currentUser, AppProperties app, SettingsService settings,
                                   java.time.Clock clock) {
        this.approvalService = approvalService;
        this.transferService = transferService;
        this.windowService = windowService;
        this.agentService = agentService;
        this.transferRepository = transferRepository;
        this.currentUser = currentUser;
        this.app = app;
        this.settings = settings;
        this.clock = clock;
    }

    @GetMapping("/transfer-approvals")
    public String page(Model model) {
        var pending = approvalService.pending();
        model.addAttribute("pending", pending);
        // Stage 17A: training compensation that the approval would book
        java.util.Map<Integer, et.epl.service.academy.TrainingCompensationService.Plan> compensation = new java.util.HashMap<>();
        pending.forEach(p -> {
            var plan = approvalService.compensationPlan(p.transfer().getId());
            if (plan != null && plan.applies()) {
                compensation.put(p.transfer().getId(), plan);
            }
        });
        model.addAttribute("compensation", compensation);
        model.addAttribute("flagged", pending.stream().filter(p -> !p.warnings().isEmpty()).count());
        model.addAttribute("pendingFees", pending.stream().map(p -> p.transfer().getFee())
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));
        model.addAttribute("approvedCount", transferRepository.countByStatus(TransferStatus.APPROVED));
        model.addAttribute("rejectedCount", transferRepository.countByStatus(TransferStatus.REJECTED));
        model.addAttribute("windows", windowService.all());
        model.addAttribute("today", java.time.LocalDate.now(clock));
        model.addAttribute("window", windowService.banner());
        model.addAttribute("noAccount", transferService.waitingForPlayerWithoutAccount());
        model.addAttribute("agents", agentService.all());
        model.addAttribute("warnPercent", app.market().warnCommissionPercent());
        if (!model.containsAttribute("windowForm")) {
            TransferWindowForm f = new TransferWindowForm();
            f.setSeason(settings.currentSeason());
            model.addAttribute("windowForm", f);
        }
        return "admin/transfer-approvals";
    }

    @PostMapping("/transfer-approvals/{id}/approve")
    public String approve(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            var r = approvalService.approve(id, currentUser.get(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminTransfer.transferApprovedThePlayerMoved", id, r.newContractId(), (r.incomeId() == null ? "" : ", income booked for the selling club"), (r.feeExpenseId() == null ? "" : ", fee expense created for the buying club"), (r.agentExpenseId() == null ? "" : ", agent fee expense created"), (r.otherTransfersCancelled() == 0 ? "" : ", " + r.otherTransfersCancelled() + " other offer(s) cancelled")));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/transfer-approvals";
    }

    @PostMapping("/transfer-approvals/{id}/reject")
    public String reject(@PathVariable Integer id, @Valid @ModelAttribute ReasonForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.adminTransfer.rejectTransfer", id, Flash.firstError(errors)));
            return "redirect:/admin/transfer-approvals";
        }
        try {
            approvalService.reject(id, currentUser.get(), form.getReason(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminTransfer.transferRejectedThePlayerStays", id));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/transfer-approvals";
    }

    @PostMapping("/transfer-approvals/{id}/player-decision")
    public String playerDecision(@PathVariable Integer id, @Valid @ModelAttribute PlayerDecisionForm form,
                                 BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/admin/transfer-approvals#noAccount";
        }
        try {
            transferService.playerDecisionByAdmin(currentUser.get(), id, form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminTransfer.thePlayerSDecisionOn", id));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/transfer-approvals#noAccount";
    }

    @PostMapping("/transfer-windows")
    public String window(@Valid @ModelAttribute("windowForm") TransferWindowForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "windowForm", form, errors);
            return "redirect:/admin/transfer-approvals#windows";
        }
        try {
            var w = windowService.create(form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminTransfer.created", w.getName(), w.getSeason()));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "windowForm", form, e.getMessage());
        }
        return "redirect:/admin/transfer-approvals#windows";
    }
}
