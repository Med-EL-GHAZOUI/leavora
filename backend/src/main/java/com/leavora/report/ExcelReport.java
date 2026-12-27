package com.leavora.report;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

final class ExcelReport {
    private ExcelReport() {
    }

    static byte[] write(List<LeaveRow> rows) {
        try (var workbook = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Congés");
            CellStyle date = workbook.createCellStyle();
            date.setDataFormat(workbook.createDataFormat().getFormat("dd/mm/yyyy"));
            var bold = workbook.createFont();
            bold.setBold(true);
            CellStyle header = workbook.createCellStyle();
            header.setFont(bold);

            Row first = sheet.createRow(0);
            for (int i = 0; i < LeaveRow.HEADERS.size(); i++) {
                first.createCell(i).setCellValue(LeaveRow.HEADERS.get(i));
                first.getCell(i).setCellStyle(header);
                sheet.setColumnWidth(i, (i == 1 || i == 2 || i == 3 ? 26 : 14) * 256);
            }
            for (int i = 0; i < rows.size(); i++) {
                LeaveRow leave = rows.get(i);
                Row row = sheet.createRow(i + 1);
                // cellules texte : un nom commençant par « = » n'est jamais évalué comme formule
                row.createCell(0).setCellValue(leave.matricule());
                row.createCell(1).setCellValue(leave.employee());
                row.createCell(2).setCellValue(leave.department());
                row.createCell(3).setCellValue(leave.type());
                row.createCell(4).setCellValue(leave.startDate());
                row.getCell(4).setCellStyle(date);
                row.createCell(5).setCellValue(leave.endDate());
                row.getCell(5).setCellStyle(date);
                row.createCell(6).setCellValue(leave.days().doubleValue());
                row.createCell(7).setCellValue(leave.status());
            }
            sheet.createFreezePane(0, 1);
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
