package et.epl.controller;

import et.epl.dto.ReasonForm;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.PhotoService;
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

/** admin/photos: every player photo and profile picture; the admin removes one with a reason (audited). */
@Controller
@RequestMapping("/admin/photos")
public class AdminPhotoController {

    private final PhotoService photoService;
    private final CurrentUser currentUser;

    public AdminPhotoController(PhotoService photoService, CurrentUser currentUser) {
        this.photoService = photoService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(Model model) {
        model.addAttribute("photos", photoService.withPhotos());
        return "admin/photos";
    }

    @PostMapping("/player/{id}/remove")
    public String removePlayer(@PathVariable Integer id, @Valid @ModelAttribute ReasonForm form, BindingResult errors,
                               HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/admin/photos";
        }
        try {
            var p = photoService.removePlayerPhoto(id, form.getReason(), currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("photos.flash.removed", p.getFirstName() + " " + p.getLastName()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/photos";
    }

    @PostMapping("/user/{id}/remove")
    public String removeUser(@PathVariable Integer id, @Valid @ModelAttribute ReasonForm form, BindingResult errors,
                             HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/admin/photos";
        }
        try {
            var u = photoService.removeUserPhoto(id, form.getReason(), currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("photos.flash.removed", u.getFullName()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/photos";
    }
}
