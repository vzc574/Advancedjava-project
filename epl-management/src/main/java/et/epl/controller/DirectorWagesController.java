package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.WagePaymentForm;
import et.epl.entity.WagePayment;
import et.epl.entity.enums.PaymentMethod;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.WagePaymentService;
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

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;

/** director/wages: monthly payroll of the director's club, payments and payroll generation. */
@Controller
@RequestMapping("/director/wages")
public class DirectorWagesController {

    private final WagePaymentService wagePaymentService;
    private final CurrentUser currentUser;
    private final Clock clock;

    public DirectorWagesController(WagePaymentService wagePaymentService, CurrentUser currentUser, Clock clock) {
        this.wagePaymentService = wagePaymentService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @GetMapping
    public String page(@RequestParam(required = false) String month,
                       @RequestParam(defaultValue = "false") boolean unpaid, Model model) {
        YearMonth ym = parseMonth(month);
        List<WagePayment> rows = wagePaymentService.month(currentUser.clubId(), ym, unpaid);
        BigDecimal due = BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        for (WagePayment w : rows) {
            due = due.add(w.getAmountDue());
            paid = paid.add(w.getAmountPaid());
        }
        model.addAttribute("rows", rows);
        model.addAttribute("month", ym.toString());
        model.addAttribute("monthFirstDay", ym.atDay(1));
        model.addAttribute("previousMonth", ym.minusMonths(1).toString());
        model.addAttribute("nextMonth", ym.plusMonths(1).toString());
        model.addAttribute("onlyUnpaid", unpaid);
        model.addAttribute("totalDue", due);
        model.addAttribute("totalPaid", paid);
        model.addAttribute("totalRemaining", due.subtract(paid));
        return "director/wages";
    }

    /** "Generate payroll for month": safe to press twice. */
    @PostMapping("/generate")
    public String generate(@RequestParam String month, HttpServletRequest request, RedirectAttributes ra) {
        YearMonth ym = parseMonth(month);
        WagePaymentService.PayrollResult result = wagePaymentService.generatePayroll(ym, currentUser.clubId(),
                currentUser.id(), request.getRemoteAddr());
        Flash.success(ra, Msg.t("flash.directorWages.payrollForWageRowS", et.epl.config.ViewFormat.monthYear(ym, true), "", result.created(), result.skipped()));
        return "redirect:/director/wages?month=" + ym;
    }

    @GetMapping("/{id}/pay")
    public String payForm(@PathVariable Integer id, Model model) {
        WagePayment wage = wagePaymentService.getForClub(id, currentUser.clubId());   // 403 for another club
        if (!model.containsAttribute("paymentForm")) {
            WagePaymentForm form = new WagePaymentForm();
            form.setAmount(WagePaymentService.remaining(wage));
            form.setPaymentDate(LocalDate.now(clock));
            form.setMethod(PaymentMethod.BANK);
            model.addAttribute("paymentForm", form);
        }
        model.addAttribute("wage", wage);
        model.addAttribute("remaining", WagePaymentService.remaining(wage));
        model.addAttribute("methods", PaymentMethod.values());
        model.addAttribute("today", LocalDate.now(clock));
        return "director/wage-pay";
    }

    @PostMapping("/{id}/pay")
    public String pay(@PathVariable Integer id, @Valid @ModelAttribute("paymentForm") WagePaymentForm form,
                      BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "paymentForm", form, errors);
            return "redirect:/director/wages/" + id + "/pay";
        }
        try {
            WagePayment wage = wagePaymentService.recordPayment(id, currentUser.clubId(), currentUser.id(), form,
                    request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.directorWages.paymentOfRecordedForStatus", et.epl.service.Money.format(form.getAmount()), wage.getContract().getPlayer().getFirstName(), wage.getContract().getPlayer().getLastName(), wage.getStatus()));
            return "redirect:/director/wages?month=" + YearMonth.from(wage.getMonth());
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "paymentForm", form, e.getMessage());
            return "redirect:/director/wages/" + id + "/pay";
        }
    }

    private YearMonth parseMonth(String month) {
        if (month == null || month.isBlank()) {
            return YearMonth.now(clock);
        }
        try {
            return YearMonth.parse(month.trim());
        } catch (DateTimeParseException e) {
            return YearMonth.now(clock);
        }
    }
}
