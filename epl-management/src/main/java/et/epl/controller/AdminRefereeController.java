package et.epl.controller;

import et.epl.dto.RefereeConflictForm;
import et.epl.dto.RefereeCreateForm;
import et.epl.dto.RefereeEditForm;
import et.epl.dto.RefereeSettingsForm;
import et.epl.entity.enums.RefereeGrade;
import et.epl.entity.enums.RefereeStatus;
import et.epl.repository.ClubRepository;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.SettingsService;
import et.epl.service.referee.RefereeService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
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

/**
 * Stage 16A, admin/referees: referees (new account with a temporary password, grade, home city, suspend / retire),
 * conflicts of interest, season ranking by rating, referee rules and fees.
 */
@Controller
@RequestMapping("/admin/referees")
public class AdminRefereeController {

    private final RefereeService refereeService;
    private final ClubRepository clubRepository;
    private final SettingsService settings;
    private final CurrentUser currentUser;

    public AdminRefereeController(RefereeService refereeService, ClubRepository clubRepository, SettingsService settings,
                                  CurrentUser currentUser) {
        this.refereeService = refereeService;
        this.clubRepository = clubRepository;
        this.settings = settings;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(@RequestParam(required = false) String season, Model model) {
        String s = season != null && SettingsService.isSeason(season) ? season : settings.currentSeason();
        model.addAttribute("referees", refereeService.all());
        model.addAttribute("conflicts", refereeService.conflicts());
        model.addAttribute("clubs", clubRepository.findAll(Sort.by("name")));
        model.addAttribute("grades", RefereeGrade.values());
        model.addAttribute("statuses", RefereeStatus.values());
        model.addAttribute("season", s);
        model.addAttribute("ranking", refereeService.ranking(s));
        model.addAttribute("feeKeys", SettingsService.REFEREE_FEE_KEYS);
        if (!model.containsAttribute("refereeForm")) {
            model.addAttribute("refereeForm", new RefereeCreateForm());
        }
        if (!model.containsAttribute("conflictForm")) {
            model.addAttribute("conflictForm", new RefereeConflictForm());
        }
        if (!model.containsAttribute("settingsForm")) {
            model.addAttribute("settingsForm", refereeService.settingsForm());
        }
        return "admin/referees";
    }

    @PostMapping
    public String create(@Valid @ModelAttribute("refereeForm") RefereeCreateForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "refereeForm", form, errors);
            return "redirect:/admin/referees#new";
        }
        try {
            RefereeService.NewReferee r = refereeService.create(currentUser.get(), form, request.getRemoteAddr());
            ra.addFlashAttribute("tempPassword", r);
            Flash.success(ra, Msg.t("referees.flash.created", form.getFullName().trim()));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "refereeForm", form, e.getMessage());
            return "redirect:/admin/referees#new";
        }
        return "redirect:/admin/referees";
    }

    @PostMapping("/{id}")
    public String update(@PathVariable Integer id, @Valid @ModelAttribute RefereeEditForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/admin/referees#list";
        }
        try {
            refereeService.update(currentUser.get(), id, form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("referees.flash.saved"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/referees#list";
    }

    @PostMapping("/conflicts")
    public String addConflict(@Valid @ModelAttribute("conflictForm") RefereeConflictForm form, BindingResult errors,
                              HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "conflictForm", form, errors);
            return "redirect:/admin/referees#conflicts";
        }
        try {
            refereeService.addConflict(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("referees.flash.conflictAdded"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "conflictForm", form, e.getMessage());
        }
        return "redirect:/admin/referees#conflicts";
    }

    @PostMapping("/conflicts/{id}/delete")
    public String deleteConflict(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            refereeService.deleteConflict(currentUser.get(), id, request.getRemoteAddr());
            Flash.success(ra, Msg.t("referees.flash.conflictDeleted"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/admin/referees#conflicts";
    }

    @PostMapping("/settings")
    public String saveSettings(@Valid @ModelAttribute("settingsForm") RefereeSettingsForm form, BindingResult errors,
                               HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "settingsForm", form, errors);
            return "redirect:/admin/referees#settings";
        }
        try {
            refereeService.saveSettings(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("referees.flash.settingsSaved"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "settingsForm", form, e.getMessage());
        }
        return "redirect:/admin/referees#settings";
    }
}
