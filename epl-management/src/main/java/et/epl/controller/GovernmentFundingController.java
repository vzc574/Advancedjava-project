package et.epl.controller;

import et.epl.service.Msg;

import et.epl.service.SettingsService;
import et.epl.dto.FundingCorrectionForm;
import et.epl.dto.FundingForm;
import et.epl.entity.GovernmentFunding;
import et.epl.repository.ClubRepository;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.FundingService;
import et.epl.service.Money;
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

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/** government/funding: record funding, correct a wrong row (negative, insert only), history, reconciliation. */
@Controller
@RequestMapping("/government/funding")
public class GovernmentFundingController {

    private final FundingService fundingService;
    private final ClubRepository clubRepository;
    private final CurrentUser currentUser;
    private final SettingsService settings;
    private final Clock clock;

    public GovernmentFundingController(FundingService fundingService, ClubRepository clubRepository, CurrentUser currentUser,
                                       SettingsService settings, Clock clock) {
        this.fundingService = fundingService;
        this.clubRepository = clubRepository;
        this.currentUser = currentUser;
        this.settings = settings;
        this.clock = clock;
    }

    @GetMapping
    public String page(@RequestParam(required = false) Integer club, @RequestParam(required = false) String year, Model model) {
        List<GovernmentFunding> rows = fundingService.history(club, year);
        model.addAttribute("rows", rows);
        model.addAttribute("totals", FundingService.totals(rows));
        model.addAttribute("reconciliation", fundingService.reconciliation());
        model.addAttribute("clubs", clubRepository.findAllByOrderByNameAsc());
        model.addAttribute("years", fundingService.budgetYears());
        model.addAttribute("originals", fundingService.history(null, null).stream().filter(g -> g.getCorrectsFunding() == null).toList());
        model.addAttribute("fClub", club);
        model.addAttribute("fYear", year);
        if (!model.containsAttribute("fundingForm")) {
            FundingForm f = new FundingForm();
            f.setDate(LocalDate.now(clock));
            f.setBudgetYear(settings.currentSeason());
            model.addAttribute("fundingForm", f);
        }
        if (!model.containsAttribute("correctionForm")) {
            model.addAttribute("correctionForm", new FundingCorrectionForm());
        }
        return "government/gov-funding";
    }

    @PostMapping
    public String record(@Valid @ModelAttribute("fundingForm") FundingForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "fundingForm", form, errors);
            return "redirect:/government/funding#record";
        }
        try {
            GovernmentFunding g = fundingService.record(form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.governmentFunding.recordedForBudgetYearThe", Money.format(g.getAmount()), g.getClub().getName(), g.getBudgetYear()));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "fundingForm", form, e.getMessage());
        }
        return "redirect:/government/funding";
    }

    @PostMapping("/correction")
    public String correct(@Valid @ModelAttribute("correctionForm") FundingCorrectionForm form, BindingResult errors,
                          HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "correctionForm", form, errors);
            return "redirect:/government/funding#correction";
        }
        try {
            GovernmentFunding g = fundingService.correct(form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.governmentFunding.correctionOfFundingRecorded", Money.format(g.getAmount()), form.getFundingId()));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "correctionForm", form, e.getMessage());
            return "redirect:/government/funding#correction";
        }
        return "redirect:/government/funding";
    }
}
