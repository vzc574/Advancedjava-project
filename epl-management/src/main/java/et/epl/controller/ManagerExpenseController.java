package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.ExpenseRequestForm;
import et.epl.entity.Expense;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.ExpenseService;
import et.epl.service.RiskPolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** manager/expense-requests: the manager's own spending requests and their status. No approve buttons. */
@Controller
@RequestMapping("/manager/expense-requests")
public class ManagerExpenseController {

    private final ExpenseService expenseService;
    private final CurrentUser currentUser;
    private final RiskPolicy riskPolicy;

    public ManagerExpenseController(ExpenseService expenseService, CurrentUser currentUser, RiskPolicy riskPolicy) {
        this.expenseService = expenseService;
        this.currentUser = currentUser;
        this.riskPolicy = riskPolicy;
    }

    /** Optional ?category=TRAVEL&amount=12000&description=... pre-fills the form (e.g. the extra cost of a trip). */
    @GetMapping
    public String page(@org.springframework.web.bind.annotation.RequestParam(required = false) et.epl.entity.enums.ExpenseCategory category,
                       @org.springframework.web.bind.annotation.RequestParam(required = false) java.math.BigDecimal amount,
                       @org.springframework.web.bind.annotation.RequestParam(required = false) String description,
                       Model model) {
        model.addAttribute("rows", expenseService.myRequests(currentUser.id()));
        model.addAttribute("risk", riskPolicy);
        DirectorExpenseController.addFormOptions(model);
        if (!model.containsAttribute("expenseForm")) {
            ExpenseRequestForm form = new ExpenseRequestForm();
            form.setCategory(category);
            form.setAmount(amount);
            form.setDescription(description == null ? null : description.substring(0, Math.min(255, description.length())));
            model.addAttribute("expenseForm", form);
        }
        return "manager/expense-requests";
    }

    @PostMapping
    public String request(@Valid @ModelAttribute("expenseForm") ExpenseRequestForm form, BindingResult errors,
                          HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            form.setReceipt(null);
            Flash.formErrors(ra, "expenseForm", form, errors);
            return "redirect:/manager/expense-requests#newExpense";
        }
        try {
            Expense e = expenseService.request(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.managerExpense.spendingRequestSentADirector", e.getId()));
        } catch (BusinessRuleException e) {
            form.setReceipt(null);
            Flash.formRuleError(ra, "expenseForm", form, e.getMessage());
            return "redirect:/manager/expense-requests#newExpense";
        }
        return "redirect:/manager/expense-requests";
    }
}
