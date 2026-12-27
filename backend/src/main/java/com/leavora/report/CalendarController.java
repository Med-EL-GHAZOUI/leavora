package com.leavora.report;

import com.leavora.security.Tenant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Absences et jours fériés d'une période. Les RH voient toute l'entreprise ; les autres leur
 * département et leur équipe directe. Le type d'un congé (maladie...) n'est visible que par
 * les RH, l'intéressé et son manager ; le motif n'apparaît jamais.
 */
@RestController
class CalendarController {
    private final JdbcClient jdbc;

    CalendarController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Absence(UUID employeeId, String employee, String type, LocalDate startDate, LocalDate endDate,
                   boolean startHalfDay, boolean endHalfDay, String status) {
    }

    record Holiday(LocalDate date, String label) {
    }

    record Calendar(List<Absence> absences, List<Holiday> holidays) {
    }

    @GetMapping("/api/v1/calendar")
    Calendar calendar(@AuthenticationPrincipal Jwt jwt, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        Period.check(from, to);
        UUID company = Tenant.companyId(jwt);
        var roles = jwt.getClaimAsStringList("roles");
        boolean hr = roles.contains("HR") || roles.contains("COMPANY_ADMIN");

        List<Absence> absences = jdbc.sql("""
                        WITH me AS (SELECT id, department_id FROM employees WHERE company_id = :company AND user_id = :user)
                        SELECT e.id AS employee_id, e.first_name || ' ' || e.last_name AS employee,
                               CASE WHEN :hr OR e.id = me.id OR e.manager_id = me.id THEN t.name END AS type,
                               r.start_date, r.end_date, r.start_half_day, r.end_half_day, r.status
                        FROM leave_requests r
                        JOIN employees e ON e.id = r.employee_id
                        JOIN leave_types t ON t.id = r.leave_type_id
                        LEFT JOIN me ON true
                        WHERE r.company_id = :company
                          AND r.start_date <= :to AND r.end_date >= :from
                          AND (:hr OR e.id = me.id OR e.manager_id = me.id OR e.department_id = me.department_id)
                          AND (r.status = 'APPROUVEE'
                               OR (r.status = 'EN_ATTENTE' AND (:hr OR e.id = me.id OR e.manager_id = me.id)))
                        ORDER BY r.start_date, e.last_name, e.first_name""")
                .param("company", company)
                .param("user", Tenant.userId(jwt))
                .param("hr", hr)
                .param("from", from)
                .param("to", to)
                .query(Absence.class)
                .list();
        List<Holiday> holidays = jdbc.sql("""
                        SELECT date, label FROM holidays
                        WHERE company_id = ? AND date BETWEEN ? AND ? ORDER BY date""")
                .params(company, from, to)
                .query(Holiday.class)
                .list();
        return new Calendar(absences, holidays);
    }
}
