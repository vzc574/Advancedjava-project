package et.epl.controller;

import et.epl.dto.ClubProfileRequestForm;
import et.epl.dto.ReasonForm;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.ClubProfileService;
import et.epl.service.Msg;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * director/club-profile (request a new logo, colours, description for the OWN club) and
 * admin/club-profile-requests (compare, approve or reject with a note).
 */
@Controller
public class ClubProfileController {

    private final ClubProfileService service;
    private final CurrentUser currentUser;

    public ClubProfileController(ClubProfileService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    // ===================================================================== director

    @GetMapping("/director/club-profile")
    public String director(Model model) {
        model.addAttribute("p", service.directorPage(currentUser.clubId()));
        if (!model.containsAttribute("profileForm")) {
            model.addAttribute("profileForm", new ClubProfileRequestForm());
        }
        return "director/club-profile";
    }

    /** The club is always the director's own club (from the login), never a request parameter. */
    @PostMapping("/director/club-profile")
    public String request(@Valid @ModelAttribute("profileForm") ClubProfileRequestForm form, BindingResult errors,
                          @RequestParam(value = "logo", required = false) MultipartFile logo,
                          HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "profileForm", form, errors);
            return "redirect:/director/club-profile";
        }
        try {
            service.request(currentUser.clubId(), form, logo, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("clubProfile.flash.requested"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "profileForm", form, e.getMessage());
        }
        return "redirect:/director/club-profile";
    }

    // ===================================================================== admin

    @GetMapping("/admin/club-profile-requests")
    public String admin(Model model) {
        model.addAttribute("p", service.adminPage());
        return "admin/club-profile-requests";
    }

    @PostMapping("/admin/club-profile-requests/{id}/approve")
    public String approve(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            var club = service.approve(id, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("clubProfile.flash.approved", club.getName()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/club-profile-requests";
    }

    @PostMapping("/admin/club-profile-requests/{id}/reject")
    public String reject(@PathVariable Integer id, @Valid @ModelAttribute ReasonForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/admin/club-profile-requests";
        }
        try {
            var r = service.reject(id, form.getReason(), currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("clubProfile.flash.rejected", r.getClub().getName()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/club-profile-requests";
    }
}
