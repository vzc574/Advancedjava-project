package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.AgentForm;
import et.epl.security.CurrentUser;
import et.epl.service.AgentService;
import et.epl.service.BusinessRuleException;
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

/** admin/agents: register, suspend and reactivate players' agents (never deleted). */
@Controller
@RequestMapping("/admin/agents")
public class AdminAgentController {

    private final AgentService agentService;
    private final CurrentUser currentUser;

    public AdminAgentController(AgentService agentService, CurrentUser currentUser) {
        this.agentService = agentService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(Model model) {
        model.addAttribute("agents", agentService.all());
        if (!model.containsAttribute("agentForm")) {
            model.addAttribute("agentForm", new AgentForm());
        }
        return "admin/agents";
    }

    @PostMapping
    public String register(@Valid @ModelAttribute("agentForm") AgentForm form, BindingResult errors,
                           HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "agentForm", form, errors);
            return "redirect:/admin/agents#register";
        }
        try {
            var a = agentService.register(form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminAgent.agentLicenceRegistered", a.getFullName(), a.getLicenceNo()));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "agentForm", form, e.getMessage());
        }
        return "redirect:/admin/agents";
    }

    @PostMapping("/{id}/suspend")
    public String suspend(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            Flash.success(ra, Msg.t("flash.adminAgent.suspended", agentService.suspend(id, currentUser.id(), request.getRemoteAddr()).getFullName()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/agents";
    }

    @PostMapping("/{id}/reactivate")
    public String reactivate(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            Flash.success(ra, Msg.t("flash.adminAgent.reactivated", agentService.reactivate(id, currentUser.id(), request.getRemoteAddr()).getFullName()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/agents";
    }
}
