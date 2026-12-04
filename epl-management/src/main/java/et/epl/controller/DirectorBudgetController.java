package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.BudgetPlanForm;
import et.epl.security.CurrentUser;
import et.epl.service.BudgetService;
import et.epl.service.BusinessRuleException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;

/** director/budget: planned vs actual per category for a season; planned amounts can be changed (audited). */
@Controller
@RequestMapping("/director/budget")
public class DirectorBudgetController {

    private final BudgetService budgetService;
    private final CurrentUser currentUser;

    public DirectorBudgetController(BudgetService budgetService, CurrentUser currentUser) {
        this.budgetService = budgetService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(@RequestParam(required = false) String season, Model model) {
        model.addAttribute("b", budgetService.page(currentUser.clubId(), season));
        return "director/budget";
    }

    @PostMapping
    public String save(@Valid @ModelAttribute BudgetPlanForm form, BindingResult errors, HttpServletRequest request,
                       RedirectAttributes ra) {
        String season = budgetService.seasonOrCurrent(form.getSeason());
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
        } else {
            try {
                budgetService.savePlanned(currentUser.clubId(), currentUser.id(), form, request.getRemoteAddr());
                Flash.success(ra, Msg.t("flash.directorBudget.plannedAmountForSaved", form.getCategory()));
            } catch (BusinessRuleException e) {
                Flash.error(ra, e.getMessage());
            }
        }
        return "redirect:/director/budget?season=" + UriUtils.encodeQueryParam(season, StandardCharsets.UTF_8);
    }
}
