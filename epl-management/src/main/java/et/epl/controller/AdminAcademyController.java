package et.epl.controller;

import et.epl.dto.AcademySettingsForm;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.SettingsService;
import et.epl.service.academy.AcademyService;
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

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Stage 17A, admin/academy: per club teams, youth players per age group, compliance (teams, consent), age-fraud
 * warnings to review, and the academy settings. No guardian data, no documents.
 */
@Controller
@RequestMapping("/admin/academy")
public class AdminAcademyController {

    private final AcademyService academyService;
    private final SettingsService settings;
    private final CurrentUser currentUser;

    public AdminAcademyController(AcademyService academyService, SettingsService settings, CurrentUser currentUser) {
        this.academyService = academyService;
        this.settings = settings;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(Model model) {
        model.addAttribute("o", academyService.adminOverview(currentUser.get()));
        if (!model.containsAttribute("settingsForm")) {
            AcademySettingsForm f = new AcademySettingsForm();
            f.setMinProAge(settings.academyMinProAge());
            f.setCompMaxAge(settings.academyCompMaxAge());
            f.setCompPercent(settings.academyCompPercent());
            f.setMinTeams(settings.academyMinTeams());
            model.addAttribute("settingsForm", f);
        }
        return "admin/academy";
    }

    @PostMapping("/fraud/{id}/review")
    public String review(@PathVariable Integer id, @RequestParam(required = false) String note, HttpServletRequest request,
                         RedirectAttributes ra) {
        try {
            academyService.reviewFraud(currentUser.get(), id, note, request.getRemoteAddr());
            Flash.success(ra, Msg.t("academy.flash.reviewed"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/academy#fraud";
    }

    @PostMapping("/settings")
    public String save(@Valid @ModelAttribute("settingsForm") AcademySettingsForm form, BindingResult errors,
                       HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "settingsForm", form, errors);
            return "redirect:/admin/academy#settings";
        }
        Map<String, String> values = new LinkedHashMap<>();
        values.put(SettingsService.ACADEMY_MIN_PRO_AGE, String.valueOf(form.getMinProAge()));
        values.put(SettingsService.ACADEMY_COMP_MAX_AGE, String.valueOf(form.getCompMaxAge()));
        values.put(SettingsService.ACADEMY_COMP_PERCENT, String.valueOf(form.getCompPercent()));
        values.put(SettingsService.ACADEMY_MIN_TEAMS, String.valueOf(form.getMinTeams()));
        try {
            settings.save(values, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("academy.flash.settingsSaved"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "settingsForm", form, e.getMessage());
        }
        return "redirect:/admin/academy";
    }
}
