package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.PasswordChangeForm;
import et.epl.security.PasswordChangeRequiredFilter;
import et.epl.security.UserPrincipal;
import et.epl.service.AccountService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** The logged-in user's profile and password change. Open to every role. */
@Controller
public class ProfileController {

    private final AccountService accountService;
    private final et.epl.service.PhotoService photoService;

    public ProfileController(AccountService accountService, et.epl.service.PhotoService photoService) {
        this.accountService = accountService;
        this.photoService = photoService;
    }

    /** Upload or replace the own profile picture (shown in the header). */
    @PostMapping("/profile/photo")
    public String photo(@AuthenticationPrincipal UserPrincipal user,
                        @org.springframework.web.bind.annotation.RequestParam(value = "photo", required = false)
                        org.springframework.web.multipart.MultipartFile photo,
                        HttpServletRequest request, RedirectAttributes redirect) {
        try {
            photoService.setUserPhoto(user.getId(), photo, request.getRemoteAddr());
            Flash.success(redirect, et.epl.service.Msg.t("profile.flash.photoSaved"));
        } catch (et.epl.service.BusinessRuleException e) {
            Flash.error(redirect, e.getMessage());
        }
        return "redirect:/profile";
    }

    @PostMapping("/profile/photo/remove")
    public String removePhoto(@AuthenticationPrincipal UserPrincipal user, HttpServletRequest request, RedirectAttributes redirect) {
        try {
            photoService.removeUserPhoto(user.getId(), null, user.getId(), request.getRemoteAddr());
            Flash.success(redirect, et.epl.service.Msg.t("profile.flash.photoRemoved"));
        } catch (et.epl.service.BusinessRuleException e) {
            Flash.error(redirect, e.getMessage());
        }
        return "redirect:/profile";
    }

    @GetMapping("/profile")
    public String profile(@AuthenticationPrincipal UserPrincipal user, HttpServletRequest request, Model model) {
        model.addAttribute("mustChangePassword", Boolean.TRUE.equals(
                request.getSession().getAttribute(PasswordChangeRequiredFilter.SESSION_FLAG)));
        model.addAttribute("account", accountService.getAccount(user.getId()));
        if (!model.containsAttribute("passwordForm")) {
            model.addAttribute("passwordForm", new PasswordChangeForm());
        }
        return "profile";
    }

    @PostMapping("/profile/password")
    public String changePassword(@AuthenticationPrincipal UserPrincipal user,
                                 @Valid @ModelAttribute("passwordForm") PasswordChangeForm form,
                                 BindingResult errors,
                                 HttpServletRequest request,
                                 Model model,
                                 RedirectAttributes redirect) {
        if (!errors.hasFieldErrors("newPassword") && !errors.hasFieldErrors("confirmPassword")
                && !form.getNewPassword().equals(form.getConfirmPassword())) {
            errors.rejectValue("confirmPassword", "mismatch", Msg.t("validation.profile.theTwoNewPasswordsDo"));
        }
        if (!errors.hasErrors()) {
            try {
                // the user id comes from the session, never from the form
                accountService.changePassword(user.getId(), form.getCurrentPassword(), form.getNewPassword(),
                        request.getRemoteAddr());
                // the temporary password is gone: the user may use the whole system again
                request.getSession().removeAttribute(PasswordChangeRequiredFilter.SESSION_FLAG);
                redirect.addFlashAttribute("passwordChanged", true);
                return "redirect:/profile";
            } catch (AccountService.WrongPasswordException e) {
                errors.rejectValue("currentPassword", "wrong", Msg.t("validation.profile.yourCurrentPasswordIsWrong"));
            } catch (AccountService.SamePasswordException e) {
                errors.rejectValue("newPassword", "same", Msg.t("validation.profile.theNewPasswordMustBe"));
            } catch (et.epl.security.PasswordPolicy.WeakPasswordException e) {
                errors.rejectValue("newPassword", "weak", Msg.t("validation.password.lettersAndDigits"));
            }
        }
        // never send typed passwords back to the browser
        form.setCurrentPassword(null);
        form.setNewPassword(null);
        form.setConfirmPassword(null);
        model.addAttribute("account", accountService.getAccount(user.getId()));
        model.addAttribute("mustChangePassword", Boolean.TRUE.equals(
                request.getSession().getAttribute(PasswordChangeRequiredFilter.SESSION_FLAG)));
        return "profile";
    }
}
