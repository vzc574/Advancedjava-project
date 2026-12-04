package et.epl.controller;

import et.epl.dto.PlayerContractForm;
import et.epl.dto.PlayerRegistrationForm;
import et.epl.entity.Contract;
import et.epl.entity.Player;
import et.epl.entity.enums.Position;
import et.epl.entity.enums.PreferredFoot;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.PlayerContractService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * director/contracts: the club's player contracts, "Register a new player" (PENDING until the league approves) and
 * "New contract" for a registered player. The club always comes from the login.
 */
@Controller
@RequestMapping("/director/contracts")
public class DirectorContractController {

    private final PlayerContractService contracts;
    private final PlayerRegistrationService registrations;
    private final CurrentUser currentUser;

    public DirectorContractController(PlayerContractService contracts, PlayerRegistrationService registrations, CurrentUser currentUser) {
        this.contracts = contracts;
        this.registrations = registrations;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String list(@RequestParam(required = false) String search, @RequestParam(defaultValue = "false") boolean endingSoon,
                       Model model) {
        model.addAttribute("c", contracts.forClub(currentUser.clubId(), search, endingSoon));
        model.addAttribute("search", search);
        model.addAttribute("endingSoon", endingSoon);
        model.addAttribute("positions", Position.values());
        model.addAttribute("feet", PreferredFoot.values());
        if (!model.containsAttribute("registrationForm")) {
            model.addAttribute("registrationForm", new PlayerRegistrationForm());
        }
        if (!model.containsAttribute("contractForm")) {
            model.addAttribute("contractForm", new PlayerContractForm());
        }
        return "director/contracts";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Integer id, Model model) {
        model.addAttribute("d", contracts.detail(id, currentUser.clubId()));
        return "director/contract-detail";
    }

    @PostMapping("/register")
    public String register(@Valid @ModelAttribute("registrationForm") PlayerRegistrationForm form, BindingResult errors,
                           HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "registrationForm", form, errors);
            return "redirect:/director/contracts#registerPanel";
        }
        try {
            Player p = registrations.register(currentUser.clubId(), form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("contracts.flash.registered", p.getFirstName() + " " + p.getLastName()));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "registrationForm", form, e.getMessage());
            return "redirect:/director/contracts#registerPanel";
        }
        return "redirect:/director/contracts";
    }

    @PostMapping("/new")
    public String create(@Valid @ModelAttribute("contractForm") PlayerContractForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "contractForm", form, errors);
            return "redirect:/director/contracts#contractPanel";
        }
        try {
            Contract c = contracts.create(currentUser.clubId(), form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("contracts.flash.created", c.getPlayer().getFirstName() + " " + c.getPlayer().getLastName()));
            return "redirect:/director/contracts/" + c.getId();
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "contractForm", form, e.getMessage());
            return "redirect:/director/contracts#contractPanel";
        }
    }
}
