package et.epl.controller;

import et.epl.dto.MedicalSettingsForm;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.SettingsService;
import et.epl.service.medical.MedicalService;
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

import java.util.LinkedHashMap;
import java.util.Map;

/** Stage 16B, admin/medical: injury counts per club and checkup share (aggregates only) + the medical settings. */
@Controller
@RequestMapping("/admin/medical")
public class AdminMedicalController {

    private final MedicalService medicalService;
    private final SettingsService settings;
    private final CurrentUser currentUser;

    public AdminMedicalController(MedicalService medicalService, SettingsService settings, CurrentUser currentUser) {
        this.medicalService = medicalService;
        this.settings = settings;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(Model model) {
        model.addAttribute("o", medicalService.adminOverview(currentUser.get()));
        if (!model.containsAttribute("settingsForm")) {
            MedicalSettingsForm form = new MedicalSettingsForm();
            form.setCheckupMonths(settings.medicalCheckupMonths());
            form.setCheckupMinPercent(settings.medicalCheckupMinPercent());
            form.setRetentionYears(settings.medicalRetentionYears());
            model.addAttribute("settingsForm", form);
        }
        return "admin/medical";
    }

    @PostMapping("/settings")
    public String save(@Valid @ModelAttribute("settingsForm") MedicalSettingsForm form, BindingResult errors,
                       HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "settingsForm", form, errors);
            return "redirect:/admin/medical#settings";
        }
        Map<String, String> values = new LinkedHashMap<>();
        values.put(SettingsService.MEDICAL_CHECKUP_MONTHS, String.valueOf(form.getCheckupMonths()));
        values.put(SettingsService.MEDICAL_CHECKUP_MIN_PERCENT, String.valueOf(form.getCheckupMinPercent()));
        values.put(SettingsService.MEDICAL_RETENTION_YEARS, String.valueOf(form.getRetentionYears()));
        try {
            settings.save(values, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("medical.flash.settingsSaved"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "settingsForm", form, e.getMessage());
        }
        return "redirect:/admin/medical";
    }
}
