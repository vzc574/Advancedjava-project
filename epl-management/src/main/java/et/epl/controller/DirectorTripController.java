package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.ReasonForm;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.TripService;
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

/** director/trip-approvals: PENDING trips with their quotes side by side; approve (3 expenses) or reject. */
@Controller
@RequestMapping("/director/trip-approvals")
public class DirectorTripController {

    private final TripService tripService;
    private final CurrentUser currentUser;

    public DirectorTripController(TripService tripService, CurrentUser currentUser) {
        this.tripService = tripService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(Model model) {
        model.addAttribute("trips", tripService.pending(currentUser.clubId()));
        model.addAttribute("meId", currentUser.id());
        return "director/trip-approvals";
    }

    @PostMapping("/{id}/approve")
    public String approve(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            tripService.approve(id, currentUser.get(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.directorTrip.tripApprovedTheSelectedHotel", id));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/director/trip-approvals";
    }

    @PostMapping("/{id}/reject")
    public String reject(@PathVariable Integer id, @Valid @ModelAttribute ReasonForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.directorTrip.rejectTrip", id, Flash.firstError(errors)));
            return "redirect:/director/trip-approvals";
        }
        try {
            tripService.reject(id, currentUser.get(), form.getReason(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.directorTrip.tripRejected", id));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/director/trip-approvals";
    }
}
