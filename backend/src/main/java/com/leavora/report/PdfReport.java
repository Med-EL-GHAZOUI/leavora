package com.leavora.report;

import com.lowagie.text.Document;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Police standard du PDF : alphabet latin seulement (pas d'arabe). */
final class PdfReport {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private PdfReport() {
    }

    static byte[] write(List<LeaveRow> rows, LocalDate from, LocalDate to) {
        var out = new ByteArrayOutputStream();
        var document = new Document(PageSize.A4.rotate(), 36, 36, 36, 36);
        PdfWriter.getInstance(document, out);
        document.open();
        document.add(new Paragraph("Congés du " + DATE.format(from) + " au " + DATE.format(to),
                FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16)));
        if (rows.isEmpty()) {
            document.add(new Paragraph("Aucune demande sur cette période."));
        } else {
            var table = new PdfPTable(new float[] {9, 18, 16, 17, 10, 10, 6, 12});
            table.setWidthPercentage(100);
            table.setSpacingBefore(12);
            table.setHeaderRows(1);
            Font bold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9);
            Font normal = FontFactory.getFont(FontFactory.HELVETICA, 9);
            for (String header : LeaveRow.HEADERS) {
                var cell = new PdfPCell(new Phrase(header, bold));
                cell.setBackgroundColor(new Color(230, 230, 230));
                table.addCell(cell);
            }
            for (LeaveRow row : rows) {
                for (String value : new String[] {row.matricule(), row.employee(), row.department(), row.type(),
                        DATE.format(row.startDate()), DATE.format(row.endDate()),
                        row.days().stripTrailingZeros().toPlainString(), row.status()}) {
                    table.addCell(new Phrase(value, normal));
                }
            }
            document.add(table);
        }
        document.close();
        return out.toByteArray();
    }
}
