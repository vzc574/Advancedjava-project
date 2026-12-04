package et.epl.controller;

import et.epl.dto.AuditFilter;
import et.epl.entity.AuditLog;
import et.epl.entity.enums.AuditAction;
import et.epl.service.AuditQueryService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/** admin/audit-log and government/audit-log (Stage 11, same page and service): READ ONLY. Filters, 50 rows per page (newest first), CSV export of the filtered rows. */
@Controller
@RequestMapping({"/admin/audit-log", "/government/audit-log"})
public class AuditLogController {

    private final AuditQueryService auditQueryService;

    public AuditLogController(AuditQueryService auditQueryService) {
        this.auditQueryService = auditQueryService;
    }

    @GetMapping
    public String page(@ModelAttribute("filter") AuditFilter filter, @RequestParam(defaultValue = "0") int page,
                       Model model, jakarta.servlet.http.HttpServletRequest request) {
        model.addAttribute("base", base(request));
        Page<AuditLog> result = auditQueryService.search(filter, page);
        model.addAttribute("page", result);
        model.addAttribute("users", auditQueryService.users());
        model.addAttribute("tables", auditQueryService.tableNames());
        model.addAttribute("actions", AuditAction.values());
        model.addAttribute("query", query(filter));
        return "admin/audit-log";
    }

    @GetMapping("/export.csv")
    public void export(@ModelAttribute AuditFilter filter, HttpServletResponse response) throws IOException {
        response.setContentType("text/csv;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Content-Disposition", "attachment; filename=\"audit-log-" + LocalDate.now() + ".csv\"");
        PrintWriter out = response.getWriter();
        auditQueryService.writeCsv(filter, out);
    }

    /** /admin/audit-log or /government/audit-log: the links of the page stay on the path it was opened with. */
    static String base(jakarta.servlet.http.HttpServletRequest request) {
        return request.getServletPath().startsWith("/government") ? "/government/audit-log" : "/admin/audit-log";
    }

    /** The filter as a query string (without page) for the paging and export links. */
    static String query(AuditFilter f) {
        UriComponentsBuilder b = UriComponentsBuilder.newInstance();
        if (f.getUserId() != null) {
            b.queryParam("userId", f.getUserId());
        }
        if (f.getAction() != null) {
            b.queryParam("action", f.getAction());
        }
        if (f.getTableName() != null && !f.getTableName().isBlank()) {
            b.queryParam("tableName", f.getTableName().trim());
        }
        if (f.getFrom() != null) {
            b.queryParam("from", f.getFrom());
        }
        if (f.getTo() != null) {
            b.queryParam("to", f.getTo());
        }
        String q = b.encode().build().getQuery();
        return q == null ? "" : q;
    }
}
