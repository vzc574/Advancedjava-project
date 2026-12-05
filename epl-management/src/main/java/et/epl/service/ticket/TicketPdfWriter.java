package et.epl.service.ticket;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import et.epl.entity.Fixture;
import et.epl.entity.Ticket;
import et.epl.entity.TicketOrder;
import et.epl.service.Money;
import et.epl.service.Msg;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Stage 15A: the PDF tickets of a PAID order (OpenPDF), one ticket per A6 page: league, fixture, date, stadium, category,
 * price, QR code (ZXing, signed text from {@link TicketCodes}), ticket code and order code. No buyer data.
 * Texts in English: the PDF's built-in fonts have no Ethiopic letters.
 */
@Component
public class TicketPdfWriter {

    private static final Color GREEN = new Color(0x0b, 0x6e, 0x4f);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", Locale.ENGLISH);

    private final TicketCodes codes;

    public TicketPdfWriter(TicketCodes codes) {
        this.codes = codes;
    }

    public byte[] write(String leagueName, TicketOrder order, List<Ticket> tickets) {
        Fixture f = order.getFixture();
        Font small = FontFactory.getFont(FontFactory.HELVETICA, 8, Color.DARK_GRAY);
        Font normal = FontFactory.getFont(FontFactory.HELVETICA, 10);
        Font bold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
        Font title = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15);
        Font head = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, GREEN);
        Font mono = FontFactory.getFont(FontFactory.COURIER_BOLD, 9);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A6, 22, 22, 20, 20);
            PdfWriter.getInstance(doc, out);
            doc.addTitle(Msg.en("ticket.pdf.title"));
            doc.open();
            int n = 0;
            for (Ticket t : tickets) {
                if (n++ > 0) {
                    doc.newPage();
                }
                doc.add(new Paragraph(leagueName.toUpperCase(Locale.ROOT) + "  -  " + Msg.en("ticket.pdf.title"), head));
                Paragraph match = new Paragraph(f.getHomeClub().getName() + "  vs  " + f.getAwayClub().getName(), title);
                match.setSpacingBefore(4);
                doc.add(match);
                doc.add(new Paragraph(WHEN.format(f.getMatchDate()), normal));
                if (f.getStadium() != null) {
                    doc.add(new Paragraph(f.getStadium().getName() + ", " + f.getStadium().getCity(), normal));
                }

                PdfPTable info = new PdfPTable(2);
                info.setWidthPercentage(100);
                info.setSpacingBefore(6);
                info.addCell(cell(Msg.en("ticket.pdf.category"), small));
                info.addCell(cell(Msg.en("ticket.pdf.price"), small));
                info.addCell(cell(t.getCategory().getName(), bold));
                info.addCell(cell(Money.format(t.getCategory().getPrice()), bold));
                doc.add(info);

                Image qr = Image.getInstance(QrCodes.image(codes.qrText(t.getTicketCode()), 360), null);
                qr.scaleAbsolute(150, 150);
                qr.setAlignment(Element.ALIGN_CENTER);
                qr.setSpacingBefore(4);
                doc.add(qr);

                Paragraph code = new Paragraph(grouped(t.getTicketCode()), mono);
                code.setAlignment(Element.ALIGN_CENTER);
                doc.add(code);
                Paragraph meta = new Paragraph(Msg.en("ticket.pdf.meta", n, tickets.size(), order.getOrderCode()), small);
                meta.setAlignment(Element.ALIGN_CENTER);
                doc.add(meta);
                Paragraph note = new Paragraph(Msg.en("ticket.pdf.note"), small);
                note.setSpacingBefore(4);
                note.setAlignment(Element.ALIGN_CENTER);
                doc.add(note);
            }
            doc.close();
            return out.toByteArray();
        } catch (DocumentException | IOException e) {
            throw new IllegalStateException("Ticket PDF could not be written", e);
        }
    }

    /** "0123456789abcdef..." -> "0123 4567 89ab ..." (easier to type at the gate). */
    public static String grouped(String code) {
        return code == null ? "" : code.replaceAll("(.{4})(?!$)", "$1 ");
    }

    private static PdfPCell cell(String text, Font font) {
        PdfPCell c = new PdfPCell(new Paragraph(text, font));
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(1);
        return c;
    }
}
