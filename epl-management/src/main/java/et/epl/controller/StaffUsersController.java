package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.UserCreateForm;
import et.epl.entity.enums.Role;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.UserManagementService;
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
 * director/staff-users: the users of the director's club. A director creates only PLAYER and MANAGER accounts.
 * The temporary password is shown once (flash attribute) and never stored in plain text.
 */
@Controller
@RequestMapping("/director/staff-users")
public class StaffUsersController {

    private final UserManagementService users;
    private final CurrentUser currentUser;

    public StaffUsersController(UserManagementService users, CurrentUser currentUser) {
        this.users = users;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(Model model) {
        Integer clubId = currentUser.clubId();
        model.addAttribute("users", users.clubUsers(clubId));
        model.addAttribute("players", users.playersWithoutAccount(clubId));
        model.addAttribute("roles", UserManagementService.DIRECTOR_MAY_CREATE);
        model.addAttribute("meId", currentUser.id());
        if (!model.containsAttribute("userForm")) {
            UserCreateForm form = new UserCreateForm();
            form.setRole(Role.MANAGER);
            model.addAttribute("userForm", form);
        }
        return "director/staff-users";
    }

    @PostMapping
    public String create(@Valid @ModelAttribute("userForm") UserCreateForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "userForm", form, errors);
            return "redirect:/director/staff-users#newUser";
        }
        try {
            ra.addFlashAttribute("tempPassword", users.create(currentUser.get(), form, request.getRemoteAddr()));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "userForm", form, e.getMessage());
            return "redirect:/director/staff-users#newUser";
        }
        return "redirect:/director/staff-users";
    }

    @PostMapping("/{id}/deactivate")
    public String deactivate(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        return setActive(id, false, request, ra);
    }

    @PostMapping("/{id}/activate")
    public String activate(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        return setActive(id, true, request, ra);
    }

    @PostMapping("/{id}/reset-password")
    public String reset(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            ra.addFlashAttribute("tempPassword", users.resetPassword(currentUser.get(), id, request.getRemoteAddr()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/director/staff-users";
    }

    private String setActive(Integer id, boolean active, HttpServletRequest request, RedirectAttributes ra) {
        try {
            users.setActive(currentUser.get(), id, active, request.getRemoteAddr());
            Flash.success(ra, active ? Msg.t("flash.staffUsers.accountReactivated") : Msg.t("flash.staffUsers.accountDeactivatedTheUserWas"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/director/staff-users";
    }
}
