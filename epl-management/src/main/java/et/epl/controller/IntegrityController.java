package et.epl.controller;

import et.epl.dto.IntegrityReportForm;
import et.epl.dto.IntegrityStatusForm;
import et.epl.entity.enums.IntegrityCategory;
import et.epl.entity.enums.IntegrityStatus;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.SettingsService;
import et.epl.service.integrity.IntegrityService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Optional;

/**
 * Stage 16A, public integrity reporting (no login needed; logged-in users may add their identity, encrypted).
 * /integrity/report -> /integrity/submitted (tracking code shown once) and /integrity/status (status only).
 * Rate-limited per IP (IntegrityRateLimiter). The IP address is not stored with the report.
 */
@Controller
@RequestMapping("/integrity")
public class IntegrityController {

    private final IntegrityService integrityService;
    private final SettingsService settings;
    private final CurrentUser currentUser;

    public IntegrityController(IntegrityService integrityService, SettingsService settings, CurrentUser currentUser) {
        this.integrityService = integrityService;
        this.settings = settings;
        this.currentUser = currentUser;
    }

    @GetMapping({"", "/report"})
    public String form(Model model) {
        model.addAttribute("categories", IntegrityCategory.values());
        model.addAttribute("fixtures", integrityService.fixturesToChoose(settings.currentSeason()));
        model.addAttribute("loggedIn", currentUser.find().isPresent());
        if (!model.containsAttribute("reportForm")) {
            model.addAttribute("reportForm", new IntegrityReportForm());
        }
        return "integrity/report";
    }

    @PostMapping("/report")
    public String submit(@Valid @ModelAttribute("reportForm") IntegrityReportForm form, BindingResult errors,
                         @RequestParam(value = "evidence", required = false) MultipartFile evidence, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "reportForm", form, errors);
            return "redirect:/integrity/report";
        }
        try {
            String code = integrityService.submit(form, evidence, currentUser.find().orElse(null));
            ra.addFlashAttribute("trackingCode", code);
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "reportForm", form, e.getMessage());
            return "redirect:/integrity/report";
        }
        return "redirect:/integrity/submitted";
    }

    @GetMapping("/submitted")
    public String submitted(Model model) {
        if (!model.containsAttribute("trackingCode")) {
            return "redirect:/integrity/report";
        }
        return "integrity/submitted";
    }

    @GetMapping("/status")
    public String statusPage(Model model) {
        if (!model.containsAttribute("statusForm")) {
            model.addAttribute("statusForm", new IntegrityStatusForm());
        }
        return "integrity/status";
    }

    @PostMapping("/status")
    public String status(@Valid @ModelAttribute("statusForm") IntegrityStatusForm form, BindingResult errors,
                         RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "statusForm", form, errors);
            return "redirect:/integrity/status";
        }
        Optional<IntegrityStatus> s = integrityService.status(form.getCode());
        if (s.isPresent()) {
            ra.addFlashAttribute("reportStatus", s.get());
        } else {
            ra.addFlashAttribute("notFound", Boolean.TRUE);
        }
        return "redirect:/integrity/status";
    }
}
