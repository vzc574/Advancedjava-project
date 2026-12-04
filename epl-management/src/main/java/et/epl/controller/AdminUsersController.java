package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.UserCreateForm;
import et.epl.entity.Player;
import et.epl.entity.enums.Role;
import et.epl.repository.ClubRepository;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** admin/users: every user of every club; the admin may create any role. */
@Controller
@RequestMapping("/admin/users")
public class AdminUsersController {

    private final UserManagementService users;
    private final ClubRepository clubRepository;
    private final CurrentUser currentUser;

    public AdminUsersController(UserManagementService users, ClubRepository clubRepository, CurrentUser currentUser) {
        this.users = users;
        this.clubRepository = clubRepository;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(@RequestParam(required = false) Integer clubId, @RequestParam(required = false) Role role,
                       @RequestParam(required = false) Boolean active, Model model) {
        var clubs = clubRepository.findAllByOrderByNameAsc();
        Map<String, List<Player>> players = new LinkedHashMap<>();
        for (var c : clubs) {
            List<Player> list = users.playersWithoutAccount(c.getId());
            if (!list.isEmpty()) {
                players.put(c.getName(), list);
            }
        }
        model.addAttribute("users", users.search(clubId, role, active));
        model.addAttribute("clubs", clubs);
        model.addAttribute("roles", Role.values());
        model.addAttribute("playersByClub", players);
        model.addAttribute("clubId", clubId);
        model.addAttribute("role", role);
        model.addAttribute("active", active);
        model.addAttribute("meId", currentUser.id());
        if (!model.containsAttribute("userForm")) {
            UserCreateForm form = new UserCreateForm();
            form.setRole(Role.DIRECTOR);
            model.addAttribute("userForm", form);
        }
        return "admin/users";
    }

    @PostMapping
    public String create(@Valid @ModelAttribute("userForm") UserCreateForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "userForm", form, errors);
            return "redirect:/admin/users#newUser";
        }
        try {
            ra.addFlashAttribute("tempPassword", users.create(currentUser.get(), form, request.getRemoteAddr()));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "userForm", form, e.getMessage());
            return "redirect:/admin/users#newUser";
        }
        return "redirect:/admin/users";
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
        return "redirect:/admin/users";
    }

    private String setActive(Integer id, boolean active, HttpServletRequest request, RedirectAttributes ra) {
        try {
            users.setActive(currentUser.get(), id, active, request.getRemoteAddr());
            Flash.success(ra, active ? Msg.t("flash.adminUsers.accountReactivated") : Msg.t("flash.adminUsers.accountDeactivatedTheUserWas"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/users";
    }
}
