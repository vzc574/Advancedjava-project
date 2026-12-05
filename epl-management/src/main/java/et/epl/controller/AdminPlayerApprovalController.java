package et.epl.controller;

import et.epl.dto.ReasonForm;
import et.epl.entity.Player;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.PlayerRegistrationService;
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

/** admin/player-approvals: pending registrations with automatic checks; approve, or reject with a reason. */
@Controller
@RequestMapping("/admin/player-approvals")
public class AdminPlayerApprovalController {

    private final PlayerRegistrationService registrations;
    private final CurrentUser currentUser;
    private final et.epl.service.academy.AcademyService academyService;

    public AdminPlayerApprovalController(PlayerRegistrationService registrations, CurrentUser currentUser,
                                         et.epl.service.academy.AcademyService academyService) {
        this.registrations = registrations;
        this.currentUser = currentUser;
        this.academyService = academyService;
    }

    @GetMapping
    public String page(Model model) {
        var pending = registrations.pending();
        model.addAttribute("pending", pending);
        // Stage 17A: "Academy graduate of <club>" for promoted youth players
        java.util.Map<Integer, String> graduates = new java.util.HashMap<>();
        pending.forEach(x -> {
            String club = academyService.graduateOf(x.player().getId());
            if (club != null) {
                graduates.put(x.player().getId(), club);
            }
        });
        model.addAttribute("graduates", graduates);
        model.addAttribute("rejected", registrations.recentlyRejected());
        return "admin/player-approvals";
    }

    @PostMapping("/{id}/approve")
    public String approve(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            Player p = registrations.approve(id, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("approvals.flash.approved", p.getFirstName() + " " + p.getLastName(), p.getClub().getName()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/player-approvals";
    }

    @PostMapping("/{id}/reject")
    public String reject(@PathVariable Integer id, @Valid @ModelAttribute ReasonForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/admin/player-approvals";
        }
        try {
            Player p = registrations.reject(id, form.getReason(), currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("approvals.flash.rejected", p.getFirstName() + " " + p.getLastName()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/player-approvals";
    }
}
