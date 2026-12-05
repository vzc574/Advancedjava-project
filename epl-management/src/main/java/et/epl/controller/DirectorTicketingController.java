package et.epl.controller;

import et.epl.dto.TicketCategoryForm;
import et.epl.dto.TicketConfirmForm;
import et.epl.entity.enums.PaymentMethod;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.Money;
import et.epl.service.Msg;
import et.epl.service.ticket.TicketOrderService;
import et.epl.service.ticket.TicketSalesService;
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
 * Stage 15A, director/ticketing: ticket categories of the club's home fixtures, open / close the sale, live sales,
 * manual payment confirmation, settlement after the match, refund list of a postponed fixture. Own club only
 * (the services check the home club and answer 403 for another club's fixture).
 */
@Controller
@RequestMapping("/director/ticketing")
public class DirectorTicketingController {

    private final TicketSalesService salesService;
    private final TicketOrderService orderService;
    private final CurrentUser currentUser;

    public DirectorTicketingController(TicketSalesService salesService, TicketOrderService orderService,
                                       CurrentUser currentUser) {
        this.salesService = salesService;
        this.orderService = orderService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("rows", salesService.homeFixtures(currentUser.clubId()));
        return "director/ticketing";
    }

    @GetMapping("/{fixtureId}")
    public String fixture(@PathVariable Integer fixtureId, Model model) {
        model.addAttribute("s", salesService.fixtureSales(currentUser.clubId(), fixtureId));
        model.addAttribute("methods", PaymentMethod.values());
        model.addAttribute("online", orderService.hasOnlineCheckout());
        if (!model.containsAttribute("categoryForm")) {
            model.addAttribute("categoryForm", new TicketCategoryForm());
        }
        if (!model.containsAttribute("confirmForm")) {
            model.addAttribute("confirmForm", new TicketConfirmForm());
        }
        return "director/ticketing-fixture";
    }

    @PostMapping("/{fixtureId}/categories")
    public String addCategory(@PathVariable Integer fixtureId, @Valid @ModelAttribute("categoryForm") TicketCategoryForm form,
                              BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "categoryForm", form, errors);
            return back(fixtureId, "categories");
        }
        try {
            salesService.addCategory(currentUser.clubId(), fixtureId, form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("ticketing.flash.categoryAdded", form.getName().trim()));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "categoryForm", form, e.getMessage());
        }
        return back(fixtureId, "categories");
    }

    @PostMapping("/{fixtureId}/categories/{categoryId}")
    public String updateCategory(@PathVariable Integer fixtureId, @PathVariable Integer categoryId,
                                 @Valid @ModelAttribute TicketCategoryForm form, BindingResult errors,
                                 HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return back(fixtureId, "categories");
        }
        try {
            salesService.updateCategory(currentUser.clubId(), fixtureId, categoryId, form, currentUser.id(),
                    request.getRemoteAddr());
            Flash.success(ra, Msg.t("ticketing.flash.categorySaved", form.getName().trim()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return back(fixtureId, "categories");
    }

    @PostMapping("/{fixtureId}/categories/{categoryId}/delete")
    public String deleteCategory(@PathVariable Integer fixtureId, @PathVariable Integer categoryId,
                                 HttpServletRequest request, RedirectAttributes ra) {
        try {
            salesService.deleteCategory(currentUser.clubId(), fixtureId, categoryId, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("ticketing.flash.categoryDeleted"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return back(fixtureId, "categories");
    }

    @PostMapping("/{fixtureId}/open")
    public String open(@PathVariable Integer fixtureId, HttpServletRequest request, RedirectAttributes ra) {
        return setOpen(fixtureId, true, request, ra);
    }

    @PostMapping("/{fixtureId}/close")
    public String close(@PathVariable Integer fixtureId, HttpServletRequest request, RedirectAttributes ra) {
        return setOpen(fixtureId, false, request, ra);
    }

    private String setOpen(Integer fixtureId, boolean open, HttpServletRequest request, RedirectAttributes ra) {
        try {
            salesService.setSalesOpen(currentUser.clubId(), fixtureId, open, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t(open ? "ticketing.flash.opened" : "ticketing.flash.closed"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return back(fixtureId, "");
    }

    @PostMapping("/{fixtureId}/orders/{orderId}/confirm")
    public String confirm(@PathVariable Integer fixtureId, @PathVariable Integer orderId,
                          @Valid @ModelAttribute("confirmForm") TicketConfirmForm form, BindingResult errors,
                          HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return back(fixtureId, "pending");
        }
        try {
            var o = orderService.confirmManual(orderId, currentUser.clubId(), currentUser.id(), form.getMethod(),
                    form.getReference(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("ticketing.flash.confirmed", o.getOrderCode(), o.getQuantity()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return back(fixtureId, "pending");
    }

    @PostMapping("/{fixtureId}/settle")
    public String settle(@PathVariable Integer fixtureId, HttpServletRequest request, RedirectAttributes ra) {
        try {
            TicketSalesService.SettlementResult r = salesService.settle(currentUser.get(), fixtureId, request.getRemoteAddr());
            Flash.success(ra, Msg.t("ticketing.flash.settled", Money.format(r.settlement().getGrossAmount()),
                    Money.format(r.settlement().getStadiumShare()), Money.format(r.settlement().getNetAmount())));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return back(fixtureId, "settlement");
    }

    private static String back(Integer fixtureId, String anchor) {
        return "redirect:/director/ticketing/" + fixtureId + (anchor.isEmpty() ? "" : "#" + anchor);
    }
}
