package et.epl.controller;

import et.epl.dto.ReportForm;
import et.epl.report.ReportData;
import et.epl.report.ReportFormat;
import et.epl.report.ReportType;
import et.epl.repository.PublicQueries;
import et.epl.security.CurrentUser;
import et.epl.security.UserPrincipal;
import et.epl.service.BusinessRuleException;
import et.epl.service.ReportService;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;

/** director/reports: PDF / Excel reports of the director's OWN club, streamed straight to the browser. */
@Controller
@RequestMapping("/director/reports")
public class DirectorReportsController {

    private final ReportService reportService;
    private final PublicQueries publicQueries;
    private final CurrentUser currentUser;
    private final Clock clock;

    public DirectorReportsController(ReportService reportService, PublicQueries publicQueries, CurrentUser currentUser,
                                     Clock clock) {
        this.reportService = reportService;
        this.publicQueries = publicQueries;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @GetMapping
    public String page(Model model) {
        if (!model.containsAttribute("reportForm")) {
            ReportForm form = new ReportForm();
            form.setType(ReportType.INCOME);
            form.setFormat(ReportFormat.PDF);
            form.setTo(LocalDate.now(clock));
            form.setFrom(LocalDate.now(clock).withDayOfMonth(1));
            model.addAttribute("reportForm", form);
        }
        model.addAttribute("types", ReportType.values());
        model.addAttribute("formats", ReportFormat.values());
        model.addAttribute("seasons", publicQueries.seasons());
        return "director/reports";
    }

    @PostMapping
    public String download(@Valid @ModelAttribute("reportForm") ReportForm form, BindingResult errors,
                           HttpServletRequest request, HttpServletResponse response, RedirectAttributes ra) throws IOException {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "reportForm", form, errors);
            return "redirect:/director/reports";
        }
        UserPrincipal me = currentUser.get();
        ReportData data;
        try {
            data = reportService.build(currentUser.clubId(), form, me.getFullName());   // own club only
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "reportForm", form, e.getMessage());
            return "redirect:/director/reports";
        }
        response.setContentType(form.getFormat().getContentType());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(reportService.fileName(data, form.getFormat())).build().toString());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
        reportService.write(data, form.getFormat(), response.getOutputStream());
        reportService.auditExport(me.getId(), currentUser.clubId(), data, form.getFormat(), request.getRemoteAddr());
        response.flushBuffer();
        return null;
    }
}
