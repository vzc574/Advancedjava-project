package et.epl.service;

import et.epl.dto.ReportForm;
import et.epl.entity.enums.AuditAction;
import et.epl.report.ExcelReportWriter;
import et.epl.report.PdfReportWriter;
import et.epl.report.ReportData;
import et.epl.report.ReportData.Column;
import et.epl.report.ReportData.Kind;
import et.epl.report.ReportFormat;
import et.epl.report.ReportType;
import et.epl.repository.ClubRepository;
import et.epl.repository.ReportQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds the downloadable reports of ONE club (clubId is a parameter, so the admin and government pages of
 * Stage 11 can reuse it; the director's controller always passes his own club). The file is streamed to the
 * browser by the controller and never stored on the server. Every download is written to the audit log (EXPORT).
 */
@Service
public class ReportService {

    public static final String LEAGUE_NAME = "Ethiopian Premier League";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ReportQueries reportQueries;
    private final BudgetService budgetService;
    private final ClubRepository clubRepository;
    private final PdfReportWriter pdfWriter;
    private final ExcelReportWriter excelWriter;
    private final AuditService auditService;
    private final SettingsService settings;
    private final Clock clock;
    private final List<ReportSection> extraSections;

    /** A report type added by a later stage (e.g. TRAVEL in Stage 9). */
    public interface ReportSection {
        ReportType type();

        List<Column> columns();

        List<List<Object>> rows(Integer clubId, LocalDate from, LocalDate toExclusive);
    }

    public ReportService(ReportQueries reportQueries, BudgetService budgetService, ClubRepository clubRepository,
                         PdfReportWriter pdfWriter, ExcelReportWriter excelWriter, AuditService auditService,
                         SettingsService settings, Clock clock,
                         org.springframework.beans.factory.ObjectProvider<ReportSection> extraSections) {
        this.reportQueries = reportQueries;
        this.budgetService = budgetService;
        this.clubRepository = clubRepository;
        this.pdfWriter = pdfWriter;
        this.excelWriter = excelWriter;
        this.auditService = auditService;
        this.settings = settings;
        this.clock = clock;
        this.extraSections = extraSections.orderedStream().toList();
    }

    /** The period of a report. toExclusive = the day after the last day. */
    public record Period(LocalDate from, LocalDate toExclusive, String label, String fileTag, String season) {
    }

    /** SEASON: the whole season (default the current one). RANGE: from - to (both required, at most 5 years). */
    public Period period(ReportForm form) {
        if ("RANGE".equalsIgnoreCase(form.getPeriod())) {
            if (form.getFrom() == null || form.getTo() == null) {
                throw new BusinessRuleException(Msg.t("error.report.enterBothDatesOfThe"));
            }
            if (form.getTo().isBefore(form.getFrom())) {
                throw new BusinessRuleException(Msg.t("error.report.theEndDateMustBe"));
            }
            if (form.getFrom().plusYears(5).isBefore(form.getTo())) {
                throw new BusinessRuleException(Msg.t("error.report.aReportCanCoverAt"));
            }
            return new Period(form.getFrom(), form.getTo().plusDays(1),
                    DATE.format(form.getFrom()) + " - " + DATE.format(form.getTo()),
                    form.getFrom() + "_" + form.getTo(), settings.seasonOf(form.getFrom()));
        }
        String season = form.getSeason() != null && SettingsService.isSeason(form.getSeason().trim())
                ? form.getSeason().trim() : settings.currentSeason();
        LocalDate from = settings.startOf(season);
        LocalDate to = settings.endExclusiveOf(season);
        return new Period(from, to, "Season " + season + " (" + DATE.format(from) + " - " + DATE.format(to.minusDays(1)) + ")",
                season.replace('/', '-'), season);
    }

    @Transactional(readOnly = true)
    public ReportData build(Integer clubId, ReportForm form, String generatedBy) {
        String clubName = clubRepository.findById(clubId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.report.clubNotFound"))).getName();
        Period p = period(form);
        ReportType type = form.getType();
        List<Column> columns;
        List<List<Object>> rows;
        switch (type) {
            case INCOME -> {
                columns = List.of(new Column("Date", Kind.DATE, 11), new Column("Source", Kind.TEXT, 13),
                        new Column("Reference", Kind.TEXT, 14), new Column("Description", Kind.TEXT, 40),
                        new Column("Recorded by", Kind.TEXT, 18), new Column("Amount (ETB)", Kind.MONEY, 16));
                rows = reportQueries.income(clubId, p.from(), p.toExclusive());
            }
            case EXPENSES -> {
                columns = List.of(new Column("Requested", Kind.DATE, 11), new Column("Category", Kind.TEXT, 12),
                        new Column("Description", Kind.TEXT, 36), new Column("Method", Kind.TEXT, 10),
                        new Column("Status", Kind.TEXT, 10), new Column("Requested by", Kind.TEXT, 18),
                        new Column("Approved by", Kind.TEXT, 18), new Column("Amount (ETB)", Kind.MONEY, 16));
                rows = reportQueries.expenses(clubId, p.from(), p.toExclusive());
            }
            case WAGES -> {
                columns = List.of(new Column("Month", Kind.TEXT, 9), new Column("Player", Kind.TEXT, 22),
                        new Column("Status", Kind.TEXT, 9), new Column("Method", Kind.TEXT, 10),
                        new Column("Reference", Kind.TEXT, 14), new Column("Paid on", Kind.DATE, 11),
                        new Column("Due (ETB)", Kind.MONEY, 14), new Column("Paid (ETB)", Kind.MONEY, 14),
                        new Column("Remaining (ETB)", Kind.MONEY, 15));
                rows = reportQueries.wages(clubId, p.from(), p.toExclusive());
            }
            case COMMERCIAL -> {
                columns = List.of(new Column("Sponsor", Kind.TEXT, 24), new Column("Type", Kind.TEXT, 13),
                        new Column("Due date", Kind.DATE, 11), new Column("Status", Kind.TEXT, 10),
                        new Column("Received on", Kind.DATE, 11), new Column("Reference", Kind.TEXT, 14),
                        new Column("Amount (ETB)", Kind.MONEY, 16), new Column("Received (ETB)", Kind.MONEY, 16));
                rows = reportQueries.commercial(clubId, p.from(), p.toExclusive(), LocalDate.now(clock));
            }
            case BUDGET -> {
                columns = List.of(new Column("Category", Kind.TEXT, 14), new Column("Planned (ETB)", Kind.MONEY, 16),
                        new Column("Actual (ETB)", Kind.MONEY, 16), new Column("Difference (ETB)", Kind.MONEY, 16),
                        new Column("Used", Kind.PERCENT, 9), new Column("Forecast (ETB)", Kind.MONEY, 16));
                rows = new ArrayList<>();
                for (BudgetService.BudgetRow r : budgetService.page(clubId, p.season()).rows()) {
                    rows.add(new ArrayList<>(java.util.Arrays.asList(r.category().name(), r.planned(), r.actual(),
                            r.difference(), r.percent(), r.forecast())));
                }
                p = new Period(settings.startOf(p.season()), settings.endExclusiveOf(p.season()), "Season " + p.season(),
                        p.season().replace('/', '-'), p.season());
            }
            default -> {
                ReportSection section = extraSections.stream().filter(s -> s.type() == type).findFirst()
                        .orElseThrow(() -> new BusinessRuleException(Msg.t("error.report.thisReportIsNotAvailable")));
                columns = section.columns();
                rows = section.rows(clubId, p.from(), p.toExclusive());
            }
        }
        String fileBase = type.name().toLowerCase() + "_" + clubName.replaceAll("[^A-Za-z0-9]", "") + "_" + p.fileTag();
        return new ReportData(LEAGUE_NAME, clubName, type.getLabel(), p.label(), generatedBy, LocalDateTime.now(clock),
                columns, rows, fileBase);
    }

    public String fileName(ReportData data, ReportFormat format) {
        return data.fileBaseName() + "." + format.getExtension();
    }

    /** Streams the file to the browser; nothing is saved on the server. */
    public void write(ReportData data, ReportFormat format, OutputStream out) throws IOException {
        if (format == ReportFormat.PDF) {
            pdfWriter.write(data, out);
        } else {
            excelWriter.write(data, out);
        }
    }

    /** EXPORT entry in the audit log for every download. */
    public void auditExport(Integer userId, Integer clubId, ReportData data, ReportFormat format, String ip) {
        auditService.log(userId, AuditAction.EXPORT, "reports", null, null,
                AuditJson.of("report", data.title(), "clubId", clubId, "period", data.period(), "format", format,
                        "rows", data.rows().size(), "file", fileName(data, format)), ip);
    }
}
