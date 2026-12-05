package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.ReportForm;
import et.epl.report.ReportData;
import et.epl.report.ReportFormat;
import et.epl.report.ReportType;
import et.epl.repository.ClubRepository;
import et.epl.security.CurrentUser;
import et.epl.security.UserPrincipal;
import et.epl.service.BusinessRuleException;
import et.epl.service.GovernmentFinanceService;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;

/**
 * government/club-finance/{id}: one club's finances, READ ONLY, plus the Stage 8/9 reports of that club
 * (PDF / Excel, audited as EXPORT).
 */
@Controller
public class GovernmentController {

    private final et.epl.repository.TicketQueries ticketQueries;

    private final GovernmentFinanceService financeService;
    private final ReportService reportService;
    private final ClubRepository clubRepository;
    private final CurrentUser currentUser;

    public GovernmentController(GovernmentFinanceService financeService, ReportService reportService,
                                ClubRepository clubRepository, CurrentUser currentUser,
                                et.epl.repository.TicketQueries ticketQueries) {
        this.ticketQueries = ticketQueries;
        this.financeService = financeService;
        this.reportService = reportService;
        this.clubRepository = clubRepository;
        this.currentUser = currentUser;
    }

    @GetMapping("/government/club-finance/{id}")
    public String clubFinance(@PathVariable Integer id, Model model) {
        var page = financeService.page(id);
        model.addAttribute("p", page);
        // Stage 15A: ticket revenue per fixture of this club (totals only, no buyer data)
        model.addAttribute("ticketRevenue", ticketQueries.fixtures(id, page.season()));
        model.addAttribute("clubs", clubRepository.findAllByOrderByNameAsc());
        model.addAttribute("reportTypes", ReportType.values());
        model.addAttribute("formats", ReportFormat.values());
        return "government/gov-club-finance";
    }

    @PostMapping("/government/club-finance/{id}/report")
    public String report(@PathVariable Integer id, @Valid @ModelAttribute ReportForm form, BindingResult errors,
                         HttpServletRequest request, HttpServletResponse response, RedirectAttributes ra) throws IOException {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/government/club-finance/" + id + "#reports";
        }
        clubRepository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.government.clubNotFound")));
        UserPrincipal me = currentUser.get();
        ReportData data;
        try {
            data = reportService.build(id, form, me.getFullName());
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
            return "redirect:/government/club-finance/" + id + "#reports";
        }
        response.setContentType(form.getFormat().getContentType());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(reportService.fileName(data, form.getFormat())).build().toString());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
        reportService.write(data, form.getFormat(), response.getOutputStream());
        reportService.auditExport(me.getId(), id, data, form.getFormat(), request.getRemoteAddr());
        response.flushBuffer();
        return null;
    }
}
