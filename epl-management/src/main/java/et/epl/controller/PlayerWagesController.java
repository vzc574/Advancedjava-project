package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.ComplaintForm;
import et.epl.entity.WagePayment;
import et.epl.entity.enums.WageStatus;
import et.epl.repository.WagePaymentRepository.UnpaidWagesSummary;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.ComplaintService;
import et.epl.service.WagePaymentService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

/**
 * player/player-payments and player/player-complaint. The player id ALWAYS comes from the
 * logged-in user, so a player can only ever see his own wages and complaints.
 */
@Controller
public class PlayerWagesController {

    private final WagePaymentService wagePaymentService;
    private final ComplaintService complaintService;
    private final et.epl.service.PerDiemService perDiemService;
    private final CurrentUser currentUser;

    public PlayerWagesController(WagePaymentService wagePaymentService, ComplaintService complaintService,
                                 et.epl.service.PerDiemService perDiemService, CurrentUser currentUser) {
        this.wagePaymentService = wagePaymentService;
        this.complaintService = complaintService;
        this.perDiemService = perDiemService;
        this.currentUser = currentUser;
    }

    @GetMapping("/player/payments")
    public String payments(@RequestParam(required = false) String status, Model model) {
        Integer playerId = currentUser.playerId();
        List<WagePayment> history = wagePaymentService.history(playerId);
        WageStatus filter = parseStatus(status);
        model.addAttribute("rows", filter == null ? history
                : history.stream().filter(w -> w.getStatus() == filter).toList());
        model.addAttribute("statuses", WageStatus.values());
        model.addAttribute("status", filter);
        model.addAttribute("unpaid", wagePaymentService.unpaid(playerId));
        model.addAttribute("totalPaid", history.stream().map(WagePayment::getAmountPaid).reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("monthsRecorded", history.size());
        model.addAttribute("perDiems", perDiemService.forPlayer(playerId));   // only this player's own
        return "player/player-payments";
    }

    @GetMapping("/player/complaint")
    public String complaintPage(Model model) {
        Integer playerId = currentUser.playerId();
        UnpaidWagesSummary unpaid = wagePaymentService.unpaid(playerId);
        if (!model.containsAttribute("complaintForm")) {
            ComplaintForm form = new ComplaintForm();
            form.setAmountOwed(unpaid.getAmountOwed());     // pre-filled from v_unpaid_wages, the player can change it
            model.addAttribute("complaintForm", form);
        }
        model.addAttribute("unpaid", unpaid);
        model.addAttribute("complaints", complaintService.forPlayer(playerId));
        model.addAttribute("hasActiveComplaint", complaintService.hasActiveComplaint(playerId));
        return "player/player-complaint";
    }

    @PostMapping("/player/complaint")
    public String fileComplaint(@Valid @ModelAttribute("complaintForm") ComplaintForm form, BindingResult errors,
                                HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "complaintForm", form, errors);
            return "redirect:/player/complaint";
        }
        try {
            complaintService.file(currentUser.playerId(), currentUser.id(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.playerWages.yourComplaintWasSentTo"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "complaintForm", form, e.getMessage());
        }
        return "redirect:/player/complaint";
    }

    private static WageStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return WageStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
