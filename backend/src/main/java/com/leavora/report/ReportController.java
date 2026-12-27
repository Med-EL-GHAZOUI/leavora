package com.leavora.report;

import com.leavora.security.Tenant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
@PreAuthorize("hasAnyRole('HR', 'COMPANY_ADMIN')")
class ReportController {
    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final JdbcClient jdbc;

    ReportController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/leaves.xlsx")
    ResponseEntity<byte[]> excel(@AuthenticationPrincipal Jwt jwt, @RequestParam LocalDate from,
                                 @RequestParam LocalDate to) {
        return file(ExcelReport.write(rows(jwt, from, to)), XLSX, "conges_" + from + "_" + to + ".xlsx");
    }

    @GetMapping("/leaves.pdf")
    ResponseEntity<byte[]> pdf(@AuthenticationPrincipal Jwt jwt, @RequestParam LocalDate from,
                               @RequestParam LocalDate to) {
        return file(PdfReport.write(rows(jwt, from, to), from, to), MediaType.APPLICATION_PDF,
                "conges_" + from + "_" + to + ".pdf");
    }

    /** Toutes les demandes qui touchent la période ; le motif n'est pas exporté. */
    private List<LeaveRow> rows(Jwt jwt, LocalDate from, LocalDate to) {
        Period.check(from, to);
        return jdbc.sql("""
                        SELECT e.matricule, e.last_name || ' ' || e.first_name AS employee, d.name AS department,
                               t.name AS type, r.start_date, r.end_date, r.days, r.status
                        FROM leave_requests r
                        JOIN employees e ON e.id = r.employee_id
                        JOIN departments d ON d.id = e.department_id
                        JOIN leave_types t ON t.id = r.leave_type_id
                        WHERE r.company_id = ? AND r.start_date <= ? AND r.end_date >= ?
                        ORDER BY e.last_name, e.first_name, r.start_date""")
                .params(Tenant.companyId(jwt), to, from)
                .query(LeaveRow.class)
                .list();
    }

    private static ResponseEntity<byte[]> file(byte[] content, MediaType type, String name) {
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(name).build().toString())
                .body(content);
    }
}
