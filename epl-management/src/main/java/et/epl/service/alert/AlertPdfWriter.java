package et.epl.service.alert;

import et.epl.service.AlertService;
import et.epl.service.Money;
import et.epl.service.ReportService;
import et.epl.service.ViewDates;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/** government/reports: the current (filtered) alert list as a landscape PDF. */
@Component
public class AlertPdfWriter {

    private static final Color GREEN = new Color(7, 137, 48);
    private static final Color RED = new Color(192, 32, 38);
    private static final Color ORANGE = new Color(196, 120, 0);

    public void write(List<AlertService.AlertView> alerts, String filterText, String generatedBy, LocalDateTime at,
                      OutputStream out) throws IOException {
        Document doc = new Document(PageSize.A4.rotate(), 30, 30, 36, 36);
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();
            doc.add(new Paragraph(ReportService.LEAGUE_NAME.toUpperCase(Locale.ROOT), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, GREEN)));
            doc.add(new Paragraph("Government alerts", FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16)));
            Font small = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.DARK_GRAY);
            doc.add(new Paragraph("Filter: " + filterText + "   |   " + alerts.size() + " alert(s)   |   generated "
                    + ViewDates.dateTime(at) + " by " + generatedBy, small));
            doc.add(new Paragraph(" "));
            PdfPTable table = new PdfPTable(new float[]{7, 12, 13, 20, 30, 10, 8, 14});
            table.setWidthPercentage(100);
            table.setHeaderRows(1);
            Font head = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8);
            Font cell = FontFactory.getFont(FontFactory.HELVETICA, 7.5f);
            for (String h : List.of("Severity", "Club", "Rule", "Alert", "Details", "Amount", "Date", "Reviewed")) {
                table.addCell(cell(h, head, Element.ALIGN_LEFT));
            }
            if (alerts.isEmpty()) {
                PdfPCell none = cell("No alerts for this filter.", cell, Element.ALIGN_CENTER);
                none.setColspan(8);
                table.addCell(none);
            }
            for (AlertService.AlertView v : alerts) {
                Alert a = v.alert();
                Color c = a.severity() == Severity.HIGH ? RED : a.severity() == Severity.MEDIUM ? ORANGE : Color.DARK_GRAY;
                table.addCell(cell(a.severity().name(), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.5f, c), Element.ALIGN_LEFT));
                table.addCell(cell(a.clubName() == null ? "League" : a.clubName(), cell, Element.ALIGN_LEFT));
                table.addCell(cell(a.ruleTitle(), cell, Element.ALIGN_LEFT));
                table.addCell(cell(a.title(), cell, Element.ALIGN_LEFT));
                table.addCell(cell(a.description(), cell, Element.ALIGN_LEFT));
                table.addCell(cell(a.amount() == null ? "" : Money.format(a.amount()), cell, Element.ALIGN_RIGHT));
                table.addCell(cell(ViewDates.date(a.date()), cell, Element.ALIGN_LEFT));
                table.addCell(cell(v.reviewed() ? ViewDates.dateTime(v.review().getReviewedAt()) + ": " + v.review().getNote() : "No",
                        cell, Element.ALIGN_LEFT));
            }
            doc.add(table);
        } catch (DocumentException e) {
            throw new IOException("Could not create the PDF", e);
        } finally {
            if (doc.isOpen()) {
                doc.close();
            }
        }
    }

    private static PdfPCell cell(String text, Font font, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, font));
        cell.setHorizontalAlignment(alignment);
        cell.setPadding(3);
        cell.setBorderColor(new Color(214, 219, 225));
        return cell;
    }
}
