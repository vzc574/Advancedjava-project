package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.AdSaleForm;
import et.epl.dto.AdSpaceForm;
import et.epl.dto.ContractForm;
import et.epl.dto.PaymentReceivedForm;
import et.epl.dto.ReasonForm;
import et.epl.entity.enums.AdLocation;
import et.epl.entity.enums.PaymentSchedule;
import et.epl.entity.enums.SponsorshipType;
import et.epl.security.CurrentUser;
import et.epl.service.AdSpaceService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** director/commercial: tabs Sponsorship | Advertising | TV | Kit supplier. The club always comes from the user. */
@Controller
@RequestMapping("/director/commercial")
public class DirectorCommercialController {

    static final Set<SponsorshipType> SPONSORSHIP = EnumSet.of(SponsorshipType.SHIRT, SponsorshipType.STADIUM,
            SponsorshipType.ADVERTISING);
    static final Set<SponsorshipType> KIT = EnumSet.of(SponsorshipType.KIT_SUPPLIER);
    private static final List<String> TABS = List.of("sponsorship", "advertising", "tv", "kit");

    private final CommercialService commercialService;
    private final AdSpaceService adSpaceService;
    private final TvDistributionService tvDistributionService;
    private final CurrentUser currentUser;
    private final Clock clock;

    public DirectorCommercialController(CommercialService commercialService, AdSpaceService adSpaceService,
                                        TvDistributionService tvDistributionService, CurrentUser currentUser, Clock clock) {
        this.commercialService = commercialService;
        this.adSpaceService = adSpaceService;
        this.tvDistributionService = tvDistributionService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @GetMapping
    public String page(@RequestParam(defaultValue = "sponsorship") String tab, Model model) {
        String active = TABS.contains(tab) ? tab : "sponsorship";
        Integer clubId = currentUser.clubId();
        model.addAttribute("tab", active);
        model.addAttribute("today", LocalDate.now(clock));
        model.addAttribute("schedules", PaymentSchedule.values());
        model.addAttribute("locations", AdLocation.values());
        switch (active) {
            case "advertising" -> model.addAttribute("adSpaces", adSpaceService.list(clubId));
            case "tv" -> {
                model.addAttribute("contracts", commercialService.leagueTvContracts());
                model.addAttribute("shares", tvDistributionService.clubShares(clubId));
            }
            case "kit" -> model.addAttribute("contracts", commercialService.clubContracts(clubId, KIT));
            default -> model.addAttribute("contracts", commercialService.clubContracts(clubId, SPONSORSHIP));
        }
        model.addAttribute("contractTypes", "kit".equals(active) ? KIT : SPONSORSHIP);
        if (!model.containsAttribute("contractForm")) {
            ContractForm form = new ContractForm();
            form.setType("kit".equals(active) ? SponsorshipType.KIT_SUPPLIER : SponsorshipType.SHIRT);
            form.setPaymentSchedule(PaymentSchedule.QUARTERLY);
            model.addAttribute("contractForm", form);
        }
        if (!model.containsAttribute("adSpaceForm")) {
            model.addAttribute("adSpaceForm", new AdSpaceForm());
        }
        return "director/commercial";
    }

    @PostMapping("/contracts")
    public String createContract(@Valid @ModelAttribute("contractForm") ContractForm form, BindingResult errors,
                                 @RequestParam(defaultValue = "sponsorship") String tab,
                                 HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            form.setDocument(null);
            Flash.formErrors(ra, "contractForm", form, errors);
            return "redirect:/director/commercial?tab=" + tab + "#newContract";
        }
        try {
            var c = commercialService.createClubContract(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.directorCommercial.contractWithSavedWithIts", c.getSponsorName()));
        } catch (BusinessRuleException e) {
            form.setDocument(null);
            Flash.formRuleError(ra, "contractForm", form, e.getMessage());
        }
        return "redirect:/director/commercial?tab=" + tab;
    }

    @PostMapping("/payments/{id}/receive")
    public String receive(@PathVariable Integer id, @Valid @ModelAttribute PaymentReceivedForm form, BindingResult errors,
                          @RequestParam(defaultValue = "sponsorship") String tab, HttpServletRequest request,
                          RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.directorCommercial.payment", id, Flash.firstError(errors)));
        } else {
            try {
                commercialService.receive(id, currentUser.get(), form, request.getRemoteAddr());
                Flash.success(ra, Msg.t("flash.directorCommercial.paymentReceivedTheIncomeWas", id));
            } catch (BusinessRuleException e) {
                Flash.error(ra, e.getMessage());
            }
        }
        return "redirect:/director/commercial?tab=" + tab;
    }

    @PostMapping("/contracts/{id}/end")
    public String endEarly(@PathVariable Integer id, @Valid @ModelAttribute ReasonForm form, BindingResult errors,
                           @RequestParam(defaultValue = "sponsorship") String tab, HttpServletRequest request,
                           RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.directorCommercial.endContract", Flash.firstError(errors)));
        } else {
            try {
                commercialService.endEarly(id, currentUser.get(), form.getReason(), request.getRemoteAddr());
                Flash.success(ra, Msg.t("flash.directorCommercial.contractEndedTodayItsLater", id));
            } catch (BusinessRuleException e) {
                Flash.error(ra, e.getMessage());
            }
        }
        return "redirect:/director/commercial?tab=" + tab;
    }

    @PostMapping("/ad-spaces")
    public String createAdSpace(@Valid @ModelAttribute("adSpaceForm") AdSpaceForm form, BindingResult errors,
                                HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "adSpaceForm", form, errors);
        } else {
            adSpaceService.create(currentUser.clubId(), currentUser.id(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.directorCommercial.adSpaceAdded"));
        }
        return "redirect:/director/commercial?tab=advertising";
    }

    @PostMapping("/ad-spaces/{id}/sell")
    public String sell(@PathVariable Integer id, @Valid @ModelAttribute AdSaleForm form, BindingResult errors,
                       HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.directorCommercial.sellAdSpace", Flash.firstError(errors)));
        } else {
            try {
                adSpaceService.sell(id, currentUser.clubId(), currentUser.id(), form, request.getRemoteAddr());
                Flash.success(ra, Msg.t("flash.directorCommercial.adSpaceSoldTo", form.getBuyer().trim()));
            } catch (BusinessRuleException e) {
                Flash.error(ra, e.getMessage());
            }
        }
        return "redirect:/director/commercial?tab=advertising";
    }

    @PostMapping("/ad-spaces/{id}/payment")
    public String adPayment(@PathVariable Integer id, @Valid @ModelAttribute PaymentReceivedForm form, BindingResult errors,
                            HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.directorCommercial.adPayment", Flash.firstError(errors)));
        } else {
            try {
                adSpaceService.recordPayment(id, currentUser.clubId(), currentUser.id(), form, request.getRemoteAddr());
                Flash.success(ra, Msg.t("flash.directorCommercial.paymentRecordedAsAdvertisingIncome"));
            } catch (BusinessRuleException e) {
                Flash.error(ra, e.getMessage());
            }
        }
        return "redirect:/director/commercial?tab=advertising";
    }
}
