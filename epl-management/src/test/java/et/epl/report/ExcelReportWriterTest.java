package et.epl.report;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExcelReportWriterTest {

    @Test
    void textThatLooksLikeAFormulaGetsAnApostrophe() {
        assertEquals("'=HYPERLINK(\"http://evil\")", ExcelReportWriter.safeText("=HYPERLINK(\"http://evil\")"));
        assertEquals("'+1+2", ExcelReportWriter.safeText("+1+2"));
        assertEquals("'-2+3", ExcelReportWriter.safeText("-2+3"));
        assertEquals("'@SUM(A1)", ExcelReportWriter.safeText("@SUM(A1)"));
        assertEquals("Tickets", ExcelReportWriter.safeText("Tickets"));
        assertEquals("", ExcelReportWriter.safeText(""));
        assertNull(ExcelReportWriter.safeText(null));
    }

    @Test
    void workbookHasNumbersFrozenHeaderFilterAndSumFormula() throws Exception {
        List<List<Object>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(Arrays.asList(LocalDate.of(2026, 10, 5), "=cmd|' /C calc'!A0", new BigDecimal("450000.00"))));
        rows.add(new ArrayList<>(Arrays.asList(LocalDate.of(2026, 10, 30), "TV share", new BigDecimal("800000.50"))));
        ReportData data = new ReportData("Ethiopian Premier League", "Saint George", "Income", "Season 2026/27",
                "Club Director", LocalDateTime.of(2026, 12, 2, 10, 0),
                List.of(new ReportData.Column("Date", ReportData.Kind.DATE, 11),
                        new ReportData.Column("Description", ReportData.Kind.TEXT, 30),
                        new ReportData.Column("Amount", ReportData.Kind.MONEY, 15)), rows, "income_SaintGeorge_2026-27");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new ExcelReportWriter().write(data, out);

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            org.apache.poi.xssf.usermodel.XSSFSheet sheet = wb.getSheetAt(0);
            int header = ExcelReportWriter.HEADER_ROW;
            assertTrue(wb.getFontAt(sheet.getRow(header).getCell(0).getCellStyle().getFontIndex()).getBold(), "bold header");
            assertEquals(header + 1, sheet.getPaneInformation().getHorizontalSplitPosition(), "header frozen");
            assertNotNull(sheet.getCTWorksheet().getAutoFilter(), "auto-filter");

            Row first = sheet.getRow(header + 1);
            assertEquals(CellType.NUMERIC, first.getCell(2).getCellType(), "money is a number, not text");
            assertEquals("#,##0.00", first.getCell(2).getCellStyle().getDataFormatString());
            assertEquals("'=cmd|' /C calc'!A0", first.getCell(1).getStringCellValue(), "formula injection escaped");

            Row total = sheet.getRow(header + 3);
            assertEquals(CellType.FORMULA, total.getCell(2).getCellType());
            assertEquals("SUM(C8:C9)", total.getCell(2).getCellFormula());
            wb.getCreationHelper().createFormulaEvaluator().evaluateAll();
            assertEquals(1250000.50, total.getCell(2).getNumericCellValue(), 0.001);
            assertTrue(sheet.getColumnWidth(1) >= 30 * 256, "column width set");
        }
    }
}
