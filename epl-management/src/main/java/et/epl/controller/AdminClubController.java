package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.ClubForm;
import et.epl.dto.LicenceForm;
import et.epl.dto.StadiumForm;
import et.epl.entity.enums.LicenceStatus;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.ClubAdminService;
import et.epl.service.LicensingService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/** admin/clubs (create / edit, licensing panel) and admin/stadiums (create / edit). Nothing is deleted. */
@Controller
public class AdminClubController {

    private final ClubAdminService clubService;
    private final LicensingService licensingService;
    private final CurrentUser currentUser;

    public AdminClubController(ClubAdminService clubService, LicensingService licensingService, CurrentUser currentUser) {
        this.clubService = clubService;
        this.licensingService = licensingService;
        this.currentUser = currentUser;
    }

    // ===================================================================== clubs

    @GetMapping("/admin/clubs")
    public String clubs(@RequestParam(required = false) Integer edit, @RequestParam(required = false) Integer licence,
                        Model model, RedirectAttributes ra) {
        var rows = clubService.rows();
        model.addAttribute("rows", rows);
        model.addAttribute("stadiums", clubService.stadiums());
        model.addAttribute("statuses", LicenceStatus.values());
        if (!model.containsAttribute("clubForm")) {
            model.addAttribute("clubForm", edit == null ? new ClubForm() : clubService.form(edit));
        }
        Integer licenceId = licence != null ? licence : (rows.isEmpty() ? null : rows.get(0).club().getId());
        if (licenceId != null) {
            var club = rows.stream().map(ClubAdminService.ClubRow::club).filter(c -> c.getId().equals(licenceId)).findFirst()
                    .orElseThrow(() -> new BusinessRuleException(Msg.t("error.adminClub.clubNotFound")));
            model.addAttribute("licenceClub", club);
            model.addAttribute("checks", licensingService.checks(licenceId));
            if (!model.containsAttribute("licenceForm")) {
                LicenceForm f = new LicenceForm();
                f.setStatus(club.getLicenceStatus());
                model.addAttribute("licenceForm", f);
            }
        }
        return "admin/admin-clubs";
    }

    @PostMapping("/admin/clubs")
    public String saveClub(@Valid @ModelAttribute("clubForm") ClubForm form, BindingResult errors,
                           @RequestParam(value = "logo", required = false) MultipartFile logo,
                           HttpServletRequest request, RedirectAttributes ra) {
        String back = "redirect:/admin/clubs" + (form.getId() == null ? "" : "?edit=" + form.getId()) + "#clubFormPanel";
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "clubForm", form, errors);
            return back;
        }
        try {
            var c = clubService.save(form, logo, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminClub.club", c.getName(), (form.getId() == null ? " created." : " saved.")));
            return "redirect:/admin/clubs?licence=" + c.getId();
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "clubForm", form, e.getMessage());
            return back;
        }
    }

    @PostMapping("/admin/clubs/{id}/licence")
    public String licence(@PathVariable Integer id, @Valid @ModelAttribute("licenceForm") LicenceForm form, BindingResult errors,
                          HttpServletRequest request, RedirectAttributes ra) {
        String back = "redirect:/admin/clubs?licence=" + id + "#licence";
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "licenceForm", form, errors);
            return back;
        }
        try {
            List<LicensingService.Check> failing = licensingService.setLicence(id, form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminClub.licenceStatusSetTo", form.getStatus()));
            if (!failing.isEmpty()) {
                Flash.warning(ra, Msg.t("flash.adminClub.automaticCheckSFailedThe", failing.size(), String.join("; ", failing.stream().map(c -> c.label() + " (" + c.detail() + ")").toList())));
            }
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "licenceForm", form, e.getMessage());
        }
        return back;
    }

    // ===================================================================== stadiums

    @GetMapping("/admin/stadiums")
    public String stadiums(@RequestParam(required = false) Integer edit, Model model) {
        model.addAttribute("stadiums", clubService.stadiums());
        model.addAttribute("clubs", clubService.rows());
        if (!model.containsAttribute("stadiumForm")) {
            model.addAttribute("stadiumForm", edit == null ? new StadiumForm() : clubService.stadiumForm(edit));
        }
        return "admin/stadiums";
    }

    @PostMapping("/admin/stadiums")
    public String saveStadium(@Valid @ModelAttribute("stadiumForm") StadiumForm form, BindingResult errors,
                              @RequestParam(value = "photo", required = false) MultipartFile photo,
                              HttpServletRequest request, RedirectAttributes ra) {
        String back = "redirect:/admin/stadiums" + (form.getId() == null ? "" : "?edit=" + form.getId()) + "#stadiumFormPanel";
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "stadiumForm", form, errors);
            return back;
        }
        try {
            var s = clubService.saveStadium(form, photo, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminClub.stadium", s.getName(), (form.getId() == null ? " created." : " saved.")));
            return "redirect:/admin/stadiums";
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "stadiumForm", form, e.getMessage());
            return back;
        }
    }
}
