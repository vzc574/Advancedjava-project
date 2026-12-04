package et.epl.dto;

import et.epl.report.ReportFormat;
import et.epl.report.ReportType;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/** director/reports: a whole season, or a date range (from + to). */
@Getter
@Setter
@NoArgsConstructor
public class ReportForm {

    @NotNull(message = "{validation.reportForm.chooseAReport}")
    private ReportType type;

    /** "SEASON" or "RANGE". */
    private String period = "SEASON";

    private String season;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate from;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate to;

    @NotNull(message = "{validation.reportForm.choosePdfOrExcel}")
    private ReportFormat format;
}
