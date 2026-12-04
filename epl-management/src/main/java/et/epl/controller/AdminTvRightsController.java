package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.ContractForm;
import et.epl.dto.PaymentReceivedForm;
import et.epl.dto.ReasonForm;
import et.epl.entity.enums.PaymentSchedule;
import et.epl.entity.enums.SponsorshipType;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.CommercialService;
import et.epl.service.TvDistributionService;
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

import java.time.Clock;
import java.time.LocalDate;

/** admin/tv-rights: league TV contracts, their payments and the distribution of each payment to the clubs. */
@Controller
@RequestMapping("/admin/tv-rights")
public class AdminTvRightsController {

    private final CommercialService commercialService;
    private final TvDistributionService tvDistributionService;
    private final CurrentUser currentUser;
    private final Clock clock;

    public AdminTvRightsController(CommercialService commercialService, TvDistributionService tvDistributionService,
                                   CurrentUser currentUser, Clock clock) {
        this.commercialService = commercialService;
        this.tvDistributionService = tvDistributionService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** Every contract made here is a league TV contract: the form starts as TV before the request is bound. */
    @ModelAttribute("contractForm")
    public ContractForm tvContractForm() {
        ContractForm form = new ContractForm();
        form.setType(SponsorshipType.TV);
        form.setPaymentSchedule(PaymentSchedule.QUARTERLY);
        return form;
    }

    @GetMapping
    public String page(Model model) {
        model.addAttribute("contracts", commercialService.leagueTvContracts());
        model.addAttribute("schedules", PaymentSchedule.values());
        model.addAttribute("today", LocalDate.now(clock));
        return "admin/tv-rights";
    }

    @PostMapping("/contracts")
    public String create(@Valid @ModelAttribute("contractForm") ContractForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        form.setType(SponsorshipType.TV);
        if (errors.hasErrors()) {
            form.setDocument(null);
            Flash.formErrors(ra, "contractForm", form, errors);
            return "redirect:/admin/tv-rights#newContract";
        }
        try {
            var c = commercialService.createLeagueTvContract(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminTvRights.tvContractWithSavedWith", c.getSponsorName()));
        } catch (BusinessRuleException e) {
            form.setDocument(null);
            Flash.formRuleError(ra, "contractForm", form, e.getMessage());
        }
        return "redirect:/admin/tv-rights";
    }

    @PostMapping("/payments/{id}/receive")
    public String receive(@PathVariable Integer id, @Valid @ModelAttribute PaymentReceivedForm form, BindingResult errors,
                          HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.adminTvRights.payment", id, Flash.firstError(errors)));
        } else {
            try {
                commercialService.receive(id, currentUser.get(), form, request.getRemoteAddr());
                Flash.success(ra, Msg.t("flash.adminTvRights.tvPaymentReceivedYouCan", id));
            } catch (BusinessRuleException e) {
                Flash.error(ra, e.getMessage());
            }
        }
        return "redirect:/admin/tv-rights";
    }

    @PostMapping("/contracts/{id}/end")
    public String endEarly(@PathVariable Integer id, @Valid @ModelAttribute ReasonForm form, BindingResult errors,
                           HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.adminTvRights.endContract", Flash.firstError(errors)));
        } else {
            try {
                commercialService.endEarly(id, currentUser.get(), form.getReason(), request.getRemoteAddr());
                Flash.success(ra, Msg.t("flash.adminTvRights.tvContractEndedTodayIts", id));
            } catch (BusinessRuleException e) {
                Flash.error(ra, e.getMessage());
            }
        }
        return "redirect:/admin/tv-rights";
    }

    /** Preview: who gets how much, before anything is saved. */
    @GetMapping("/payments/{id}/distribute")
    public String preview(@PathVariable Integer id, Model model) {
        model.addAttribute("p", tvDistributionService.preview(id));
        return "admin/tv-distribute";
    }

    @PostMapping("/payments/{id}/distribute")
    public String distribute(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            int clubs = tvDistributionService.distribute(id, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminTvRights.tvPaymentDistributedOneTv", id, clubs));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/tv-rights/payments/" + id + "/distribute";
    }
}
