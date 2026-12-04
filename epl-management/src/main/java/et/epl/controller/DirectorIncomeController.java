package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.IncomeForm;
import et.epl.dto.ReasonForm;
import et.epl.entity.Income;
import et.epl.entity.enums.IncomeSource;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.IncomeService;
import et.epl.service.Money;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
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

/** director/income: list with filters and totals, add income, reverse a wrong income. No edit, no delete. */
@Controller
@RequestMapping("/director/income")
public class DirectorIncomeController {

    private final IncomeService incomeService;
    private final CurrentUser currentUser;
    private final Clock clock;

    public DirectorIncomeController(IncomeService incomeService, CurrentUser currentUser, Clock clock) {
        this.incomeService = incomeService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @GetMapping
    public String page(@RequestParam(required = false) IncomeSource source,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       Model model) {
        model.addAttribute("list", incomeService.list(currentUser.clubId(), source, from, to));
        model.addAttribute("sources", IncomeSource.values());
        model.addAttribute("source", source);
        model.addAttribute("from", from);
        model.addAttribute("to", to);
        model.addAttribute("today", LocalDate.now(clock));
        if (!model.containsAttribute("incomeForm")) {
            IncomeForm form = new IncomeForm();
            form.setDate(LocalDate.now(clock));
            model.addAttribute("incomeForm", form);
        }
        return "director/income";
    }

    @PostMapping
    public String add(@Valid @ModelAttribute("incomeForm") IncomeForm form, BindingResult errors,
                      HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "incomeForm", form, errors);
            return "redirect:/director/income#addIncome";
        }
        try {
            Income income = incomeService.record(currentUser.clubId(), currentUser.id(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.directorIncome.incomeOfSavedReference", Money.format(income.getAmount()), income.getReference()));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "incomeForm", form, e.getMessage());
        }
        return "redirect:/director/income";
    }

    @GetMapping("/{id}/reverse")
    public String reverseForm(@PathVariable Integer id, Model model, RedirectAttributes ra) {
        Income income = incomeService.getForClub(id, currentUser.clubId());   // 403 for another club
        if (Boolean.TRUE.equals(income.getIsReversal())) {
            Flash.error(ra, Msg.t("flash.directorIncome.aReversalCannotBeReversed"));
            return "redirect:/director/income";
        }
        if (incomeService.isReversed(id)) {
            Flash.error(ra, Msg.t("flash.directorIncome.thisIncomeHasAlreadyBeen"));
            return "redirect:/director/income";
        }
        model.addAttribute("income", income);
        if (!model.containsAttribute("reasonForm")) {
            model.addAttribute("reasonForm", new ReasonForm());
        }
        return "director/income-reverse";
    }

    @PostMapping("/{id}/reverse")
    public String reverse(@PathVariable Integer id, @Valid @ModelAttribute("reasonForm") ReasonForm form,
                          BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "reasonForm", form, errors);
            return "redirect:/director/income/" + id + "/reverse";
        }
        try {
            incomeService.reverse(id, currentUser.clubId(), currentUser.id(), form.getReason(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.directorIncome.incomeHasBeenReversedThe", id));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/director/income";
    }
}
