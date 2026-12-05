package et.epl.controller;

import et.epl.dto.IntegrityUpdateForm;
import et.epl.entity.enums.IntegrityStatus;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.Msg;
import et.epl.service.integrity.IntegrityService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Stage 16A, admin/integrity: the list of integrity reports (no contact, no description), one report with the decrypted
 * contact (every opening audited), its evidence (private file, audited) and the status changes with notes.
 */
@Controller
@RequestMapping("/admin/integrity")
public class AdminIntegrityController {

    private final IntegrityService integrityService;
    private final CurrentUser currentUser;

    public AdminIntegrityController(IntegrityService integrityService, CurrentUser currentUser) {
        this.integrityService = integrityService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("reports", integrityService.list());
        model.addAttribute("counts", integrityService.counts());
        model.addAttribute("statuses", IntegrityStatus.values());
        return "admin/integrity";
    }

    @GetMapping("/{id}")
    public String view(@PathVariable Integer id, HttpServletRequest request, Model model, RedirectAttributes ra) {
        try {
            model.addAttribute("r", integrityService.view(currentUser.get(), id, request.getRemoteAddr()));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
            return "redirect:/admin/integrity";
        }
        model.addAttribute("statuses", IntegrityStatus.values());
        if (!model.containsAttribute("updateForm")) {
            model.addAttribute("updateForm", new IntegrityUpdateForm());
        }
        return "admin/integrity-report";
    }

    @GetMapping("/{id}/evidence")
    public ResponseEntity<Resource> evidence(@PathVariable Integer id, HttpServletRequest request) {
        IntegrityService.Evidence e = integrityService.evidence(currentUser.get(), id, request.getRemoteAddr());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(e.contentType()))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(e.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(e.resource());
    }

    @PostMapping("/{id}/status")
    public String update(@PathVariable Integer id, @Valid @ModelAttribute("updateForm") IntegrityUpdateForm form,
                         BindingResult errors, HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "updateForm", form, errors);
            return "redirect:/admin/integrity/" + id;
        }
        try {
            integrityService.update(currentUser.get(), id, form.getStatus(), form.getNote(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("integrityAdmin.flash.updated"));
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "updateForm", form, e.getMessage());
        }
        return "redirect:/admin/integrity/" + id;
    }
}
