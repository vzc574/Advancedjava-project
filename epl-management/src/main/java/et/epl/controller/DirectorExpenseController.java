package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.ExpensePaidForm;
import et.epl.dto.ExpenseRequestForm;
import et.epl.dto.ReasonForm;
import et.epl.entity.Expense;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.ExpenseStatus;
import et.epl.entity.enums.PaymentMethod;
import et.epl.security.CurrentUser;
import et.epl.security.UserPrincipal;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** director/expenses: tabs Pending / Approved / Rejected / Paid, own requests, approve, reject, mark paid. */
@Controller
@RequestMapping("/director/expenses")
public class DirectorExpenseController {

    private final ExpenseService expenseService;
    private final CurrentUser currentUser;
    private final RiskPolicy riskPolicy;
    private final Clock clock;

    public DirectorExpenseController(ExpenseService expenseService, CurrentUser currentUser, RiskPolicy riskPolicy,
                                     Clock clock) {
        this.expenseService = expenseService;
        this.currentUser = currentUser;
        this.riskPolicy = riskPolicy;
        this.clock = clock;
    }

    @GetMapping
    public String page(@RequestParam(defaultValue = "pending") String tab, Model model) {
        UserPrincipal me = currentUser.get();
        Map<ExpenseStatus, List<Expense>> tabs = expenseService.tabsForClub(currentUser.clubId());
        ExpenseStatus active;
        try {
            active = ExpenseStatus.valueOf(tab.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            active = ExpenseStatus.PENDING;
        }
        model.addAttribute("tabs", tabs);
        model.addAttribute("activeTab", active);
        model.addAttribute("rows", tabs.get(active));
        model.addAttribute("statuses", ExpenseStatus.values());
        model.addAttribute("meId", me.getId());
        model.addAttribute("otherDirectorExists", expenseService.otherDirectorExists(me.getClubId(), me.getId()));
        model.addAttribute("risk", riskPolicy);
        model.addAttribute("today", LocalDate.now(clock));
        addFormOptions(model);
        if (!model.containsAttribute("expenseForm")) {
            model.addAttribute("expenseForm", new ExpenseRequestForm());
        }
        return "director/expenses";
    }

    @PostMapping
    public String request(@Valid @ModelAttribute("expenseForm") ExpenseRequestForm form, BindingResult errors,
                          HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            form.setReceipt(null);
            Flash.formErrors(ra, "expenseForm", form, errors);
            return "redirect:/director/expenses#newExpense";
        }
        try {
            Expense e = expenseService.request(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.directorExpense.spendingRequestSavedAsPending", e.getId()));
        } catch (BusinessRuleException e) {
            form.setReceipt(null);
            Flash.formRuleError(ra, "expenseForm", form, e.getMessage());
            return "redirect:/director/expenses#newExpense";
        }
        return "redirect:/director/expenses?tab=pending";
    }

    @PostMapping("/{id}/approve")
    public String approve(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            String warning = expenseService.approve(id, currentUser.get(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.directorExpense.requestApproved", id));
            if (warning != null) {
                Flash.warning(ra, warning);
            }
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/director/expenses?tab=pending";
    }

    @PostMapping("/{id}/reject")
    public String reject(@PathVariable Integer id, @Valid @ModelAttribute ReasonForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.directorExpense.rejectRequest", id, Flash.firstError(errors)));
            return "redirect:/director/expenses?tab=pending";
        }
        try {
            expenseService.reject(id, currentUser.get(), form.getReason(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.directorExpense.requestRejected", id));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/director/expenses?tab=pending";
    }

    @PostMapping("/{id}/paid")
    public String markPaid(@PathVariable Integer id, @Valid @ModelAttribute ExpensePaidForm form, BindingResult errors,
                           HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.directorExpense.markAsPaid", id, Flash.firstError(errors)));
            return "redirect:/director/expenses?tab=approved";
        }
        try {
            expenseService.markPaid(id, currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.directorExpense.requestMarkedAsPaidReference", id, form.getPaymentReference().trim()));
            return "redirect:/director/expenses?tab=paid";
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
            return "redirect:/director/expenses?tab=approved";
        }
    }

    static void addFormOptions(Model model) {
        model.addAttribute("categories", ExpenseCategory.requestable());
        model.addAttribute("methods", PaymentMethod.values());
    }
}
