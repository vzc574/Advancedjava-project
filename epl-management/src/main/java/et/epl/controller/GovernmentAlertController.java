package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.AlertReviewForm;
import et.epl.repository.ClubRepository;
import et.epl.security.CurrentUser;
import et.epl.service.AlertService;
import et.epl.service.BusinessRuleException;
import et.epl.service.alert.AlertPdfWriter;
import et.epl.service.alert.Severity;
import et.epl.entity.enums.AuditAction;
import et.epl.service.AuditJson;
import et.epl.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** government/reports: the alerts (filters, counts), "mark as reviewed" (insert only) and the PDF export. */
@Controller
@RequestMapping("/government/reports")
public class GovernmentAlertController {

    private final AlertService alertService;
    private final AlertPdfWriter pdfWriter;
    private final ClubRepository clubRepository;
    private final AuditService auditService;
    private final CurrentUser currentUser;
    private final Clock clock;

    public GovernmentAlertController(AlertService alertService, AlertPdfWriter pdfWriter, ClubRepository clubRepository,
                                     AuditService auditService, CurrentUser currentUser, Clock clock) {
        this.alertService = alertService;
        this.pdfWriter = pdfWriter;
        this.clubRepository = clubRepository;
        this.auditService = auditService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @GetMapping
    public String page(@RequestParam(required = false) Integer club, @RequestParam(required = false) Severity severity,
                       @RequestParam(required = false) String rule, @RequestParam(required = false) String reviewed, Model model) {
        AlertService.Filter f = new AlertService.Filter(club, severity, rule, reviewed);
        model.addAttribute("page", alertService.page(f));
        model.addAttribute("rules", alertService.rules());
        model.addAttribute("clubs", clubRepository.findAllByOrderByNameAsc());
        model.addAttribute("severities", Severity.values());
        model.addAttribute("fClub", club);
        model.addAttribute("fSeverity", severity);
        model.addAttribute("fRule", rule);
        model.addAttribute("fReviewed", f.reviewedOrDefault());
        model.addAttribute("query", query(f));
        if (!model.containsAttribute("reviewForm")) {
            model.addAttribute("reviewForm", new AlertReviewForm());
        }
        return "government/gov-reports";
    }

    @PostMapping("/review")
    public String review(@Valid @ModelAttribute("reviewForm") AlertReviewForm form, BindingResult errors,
                         @RequestParam(required = false) String back, HttpServletRequest request, RedirectAttributes ra) {
        String target = "redirect:/government/reports" + (back == null || back.isBlank() || !back.matches("[A-Za-z0-9=&_%.:-]*")
                ? "" : "?" + back);
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.governmentAlert.review", Flash.firstError(errors)));
            return target;
        }
        try {
            alertService.review(form.getAlertKey(), form.getNote(), currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.governmentAlert.alertMarkedAsReviewedIt"));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return target;
    }

    @GetMapping("/export.pdf")
    public void export(@RequestParam(required = false) Integer club, @RequestParam(required = false) Severity severity,
                       @RequestParam(required = false) String rule, @RequestParam(required = false) String reviewed,
                       HttpServletRequest request, HttpServletResponse response) throws IOException {
        AlertService.Filter f = new AlertService.Filter(club, severity, rule, reviewed);
        AlertService.AlertPage page = alertService.page(f);
        response.setContentType("application/pdf");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename("alerts-" + LocalDate.now(clock) + ".pdf").build().toString());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
        pdfWriter.write(page.alerts(), filterText(f), currentUser.get().getFullName(), LocalDateTime.now(clock),
                response.getOutputStream());
        auditService.log(currentUser.id(), AuditAction.EXPORT, "alert_reviews", null, null,
                AuditJson.of("report", "government alerts", "format", "PDF", "filter", filterText(f), "rows", page.alerts().size()),
                request.getRemoteAddr());
        response.flushBuffer();
    }

    private String filterText(AlertService.Filter f) {
        StringBuilder sb = new StringBuilder();
        if (f.clubId() != null) {
            clubRepository.findById(f.clubId()).ifPresent(c -> sb.append("club ").append(c.getName()).append(", "));
        }
        if (f.severity() != null) {
            sb.append("severity ").append(f.severity()).append(", ");
        }
        if (f.rule() != null && !f.rule().isBlank()) {
            sb.append("rule ").append(f.rule()).append(", ");
        }
        sb.append(switch (f.reviewedOrDefault()) {
            case "yes" -> "reviewed only";
            case "all" -> "reviewed and not reviewed";
            default -> "not reviewed";
        });
        return sb.toString();
    }

    static String query(AlertService.Filter f) {
        UriComponentsBuilder b = UriComponentsBuilder.newInstance();
        if (f.clubId() != null) {
            b.queryParam("club", f.clubId());
        }
        if (f.severity() != null) {
            b.queryParam("severity", f.severity());
        }
        if (f.rule() != null && !f.rule().isBlank()) {
            b.queryParam("rule", f.rule());
        }
        if (f.reviewed() != null && !f.reviewed().isBlank()) {
            b.queryParam("reviewed", f.reviewed());
        }
        String q = b.encode().build().getQuery();
        return q == null ? "" : q;
    }
}
