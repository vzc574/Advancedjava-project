package et.epl.controller;

import et.epl.dto.AcademyEvaluationForm;
import et.epl.dto.AcademyPlayerEditForm;
import et.epl.dto.AcademyPlayerForm;
import et.epl.dto.AcademyPromoteForm;
import et.epl.dto.AcademySessionForm;
import et.epl.dto.AcademyTeamForm;
import et.epl.entity.AcademyPlayer;
import et.epl.entity.Player;
import et.epl.entity.enums.AcademySessionType;
import et.epl.entity.enums.AgeGroup;
import et.epl.entity.enums.Position;
import et.epl.entity.enums.PreferredFoot;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.SettingsService;
import et.epl.service.academy.AcademyService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * Stage 17A, the youth academy (roles ACADEMY and DIRECTOR, own club only - checked in {@link AcademyService}):
 * dashboard, teams, youth players (register, file, update, evaluations, documents, promotion), sessions and attendance.
 */
@Controller
@RequestMapping("/academy")
public class AcademyController {

    private final AcademyService academyService;
    private final SettingsService settings;
    private final CurrentUser currentUser;

    public AcademyController(AcademyService academyService, SettingsService settings, CurrentUser currentUser) {
        this.academyService = academyService;
        this.settings = settings;
        this.currentUser = currentUser;
    }

    @GetMapping({"", "/dashboard"})
    public String dashboard(Model model) {
        model.addAttribute("d", academyService.dashboard(currentUser.get()));
        return "academy/dashboard";
    }

    // ------------------------------------------------------------------ teams + registration

    @GetMapping("/teams")
    public String teams(Model model) {
        AcademyService.TeamsPage page = academyService.teams(currentUser.get());
        model.addAttribute("page", page);
        model.addAttribute("ageGroups", AgeGroup.values());
        model.addAttribute("positions", Position.values());
        if (!model.containsAttribute("teamForm")) {
            AcademyTeamForm f = new AcademyTeamForm();
            f.setSeason(page.season());
            model.addAttribute("teamForm", f);
        }
        if (!model.containsAttribute("playerForm")) {
            AcademyPlayerForm f = new AcademyPlayerForm();
            f.setJoinedDate(LocalDate.now());
            model.addAttribute("playerForm", f);
        }
        return "academy/teams";
    }

    @PostMapping("/teams")
    public String createTeam(@Valid @ModelAttribute("teamForm") AcademyTeamForm form, BindingResult errors,
                             HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "teamForm", form, errors);
            return "redirect:/academy/teams#newTeam";
        }
        try {
            academyService.createTeam(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("academy.flash.teamCreated", form.getAgeGroup(), form.getSeason()));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "teamForm", form, e.getMessage());
            return "redirect:/academy/teams#newTeam";
        }
        return "redirect:/academy/teams";
    }

    @PostMapping("/players")
    public String register(@Valid @ModelAttribute("playerForm") AcademyPlayerForm form, BindingResult errors,
                           HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            clearFiles(form);
            Flash.formErrors(ra, "playerForm", form, errors);
            return "redirect:/academy/teams#newPlayer";
        }
        try {
            AcademyService.Registered r = academyService.register(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("academy.flash.registered", r.player().fullName()));
            if (!r.fraudWarnings().isEmpty()) {
                Flash.warning(ra, Msg.t("academy.flash.fraud", String.join(" ", r.fraudWarnings())));
            }
            return "redirect:/academy/player/" + r.player().getId();
        } catch (BusinessRuleException e) {
            clearFiles(form);
            Flash.formRuleError(ra, "playerForm", form, e.getMessage());
            return "redirect:/academy/teams#newPlayer";
        }
    }

    private static void clearFiles(AcademyPlayerForm form) {
        form.setBirthDocument(null);
        form.setConsentDocument(null);
    }

    // ------------------------------------------------------------------ one youth player

    @GetMapping("/player/{id}")
    public String player(@PathVariable Integer id, Model model) {
        AcademyService.PlayerFile f = academyService.playerFile(currentUser.get(), id);
        model.addAttribute("f", f);
        model.addAttribute("positions", Position.values());
        model.addAttribute("feet", PreferredFoot.values());
        AcademyPlayer p = f.player();
        if (!model.containsAttribute("editForm")) {
            AcademyPlayerEditForm e = new AcademyPlayerEditForm();
            e.setTeamId(p.getTeam().getId());
            e.setPosition(p.getPosition());
            e.setGuardianName(p.getGuardianName());
            e.setGuardianPhone(p.getGuardianPhone());
            e.setSchoolName(p.getSchoolName());
            e.setConsentGiven(p.isConsentGiven());
            e.setConsentDate(p.getConsentDate());
            model.addAttribute("editForm", e);
        }
        if (!model.containsAttribute("evaluationForm")) {
            AcademyEvaluationForm e = new AcademyEvaluationForm();
            e.setEvalDate(LocalDate.now());
            model.addAttribute("evaluationForm", e);
        }
        if (!model.containsAttribute("promoteForm")) {
            model.addAttribute("promoteForm", new AcademyPromoteForm());
        }
        return "academy/player";
    }

    @PostMapping("/player/{id}")
    public String update(@PathVariable Integer id, @Valid @ModelAttribute("editForm") AcademyPlayerEditForm form,
                         BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        String back = "redirect:/academy/player/" + id;
        if (errors.hasErrors()) {
            form.setConsentDocument(null);
            Flash.formErrors(ra, "editForm", form, errors);
            return back + "#edit";
        }
        try {
            academyService.update(currentUser.get(), id, form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("academy.flash.updated"));
        } catch (BusinessRuleException e) {
            form.setConsentDocument(null);
            Flash.formRuleError(ra, "editForm", form, e.getMessage());
            return back + "#edit";
        }
        return back;
    }

    @PostMapping("/player/{id}/leave")
    public String leave(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        try {
            academyService.leave(currentUser.get(), id, request.getRemoteAddr());
            Flash.success(ra, Msg.t("academy.flash.left"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/academy/player/" + id;
    }

    @PostMapping("/player/{id}/evaluations")
    public String evaluate(@PathVariable Integer id, @Valid @ModelAttribute("evaluationForm") AcademyEvaluationForm form,
                           BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        String back = "redirect:/academy/player/" + id;
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "evaluationForm", form, errors);
            return back + "#evaluations";
        }
        try {
            academyService.evaluate(currentUser.get(), id, form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("academy.flash.evaluated"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "evaluationForm", form, e.getMessage());
            return back + "#evaluations";
        }
        return back + "#evaluations";
    }

    @PostMapping("/player/{id}/promote")
    public String promote(@PathVariable Integer id, @Valid @ModelAttribute("promoteForm") AcademyPromoteForm form,
                          BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        String back = "redirect:/academy/player/" + id;
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "promoteForm", form, errors);
            return back + "#promote";
        }
        try {
            Player p = academyService.promote(currentUser.get(), id, form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("academy.flash.promoted", p.getFirstName() + " " + p.getLastName()));
            return "redirect:/director/contracts";
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "promoteForm", form, e.getMessage());
            return back + "#promote";
        }
    }

    @GetMapping("/player/{id}/document/{which}")
    public ResponseEntity<Resource> document(@PathVariable Integer id, @PathVariable String which) {
        AcademyService.DocumentFile file = academyService.document(currentUser.get(), id, which);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(file.resource());
    }

    // ------------------------------------------------------------------ sessions

    @GetMapping("/sessions")
    public String sessions(Model model) {
        model.addAttribute("page", academyService.sessions(currentUser.get()));
        model.addAttribute("types", AcademySessionType.values());
        if (!model.containsAttribute("sessionForm")) {
            AcademySessionForm f = new AcademySessionForm();
            f.setSessionDate(LocalDate.now());
            model.addAttribute("sessionForm", f);
        }
        return "academy/sessions";
    }

    @PostMapping("/sessions")
    public String createSession(@Valid @ModelAttribute("sessionForm") AcademySessionForm form, BindingResult errors,
                                HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "sessionForm", form, errors);
            return "redirect:/academy/sessions#newSession";
        }
        try {
            var s = academyService.createSession(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("academy.flash.sessionCreated"));
            return "redirect:/academy/session/" + s.getId();
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "sessionForm", form, e.getMessage());
            return "redirect:/academy/sessions#newSession";
        }
    }

    @GetMapping("/session/{id}")
    public String session(@PathVariable Integer id, Model model) {
        model.addAttribute("s", academyService.session(currentUser.get(), id));
        return "academy/session";
    }

    @PostMapping("/session/{id}")
    public String attendance(@PathVariable Integer id, @RequestParam(name = "present", required = false) List<Integer> present,
                             @RequestParam(required = false) String score, HttpServletRequest request, RedirectAttributes ra) {
        try {
            int n = academyService.saveAttendance(currentUser.get(), id, present, score, request.getRemoteAddr());
            Flash.success(ra, Msg.t("academy.flash.attendance", n));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/academy/session/" + id;
    }
}
