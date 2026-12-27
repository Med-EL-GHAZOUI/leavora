package com.leavora.dashboard;

import com.leavora.security.Tenant;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Les RH voient toute l'entreprise, un manager ses collaborateurs directs.
 * Les motifs des demandes ne sortent pas d'ici.
 */
@RestController
@RequestMapping("/api/v1/dashboard")
class DashboardController {
    private static final int UPCOMING_DAYS = 30;

    private final JdbcClient jdbc;
    private final Clock clock;

    DashboardController(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    record Total(String name, BigDecimal days) {
    }

    record MonthTotal(int month, BigDecimal days) {
    }

    record Absence(String employee, String type, LocalDate startDate, LocalDate endDate, BigDecimal days,
                   String status) {
    }

    record Dashboard(String scope, int year, long headcount, long pendingRequests, BigDecimal approvedDays,
                     List<Absence> absentToday, List<Absence> upcoming, List<Total> byDepartment, List<Total> byType,
                     List<MonthTotal> byMonth) {
    }

    /** Employés du périmètre. Sans fiche employé, un manager n'a personne. */
    private static final String SCOPE = """
            e.company_id = :company AND e.status = 'ACTIVE' AND (:everyone OR e.manager_id =
              (SELECT m.id FROM employees m WHERE m.user_id = :user AND m.company_id = :company))
            """;

    private static final String REQUESTS = """
            FROM leave_requests r
            JOIN employees e ON e.id = r.employee_id
            JOIN departments d ON d.id = e.department_id
            JOIN leave_types t ON t.id = r.leave_type_id
            WHERE\s""" + SCOPE;

    /** Un congé est rattaché à son mois de début ; une demande ne change pas d'année. */
    private static final String APPROVED_IN_YEAR = REQUESTS
            + " AND r.status = 'APPROUVEE' AND extract(year FROM r.start_date) = :year ";

    private static final String ABSENCES = """
            SELECT e.first_name || ' ' || e.last_name AS employee, t.name AS type, r.start_date, r.end_date,
                   r.days, r.status
            """ + REQUESTS;

    @GetMapping
    @PreAuthorize("hasAnyRole('MANAGER', 'HR', 'COMPANY_ADMIN')")
    @Transactional(readOnly = true)
    Dashboard get(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) Integer year) {
        UUID company = Tenant.companyId(jwt);
        UUID user = Tenant.userId(jwt);
        var roles = jwt.getClaimAsStringList("roles");
        boolean everyone = roles.contains("HR") || roles.contains("COMPANY_ADMIN");
        LocalDate today = LocalDate.now(clock);
        int selected = year == null ? today.getYear() : year;
        if (selected < 2000 || selected > 2100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Année hors limites");
        }

        long headcount = scoped("SELECT count(*) FROM employees e WHERE " + SCOPE, company, user, everyone)
                .query(Long.class).single();
        long pending = scoped("SELECT count(*) " + REQUESTS + " AND r.status = 'EN_ATTENTE'", company, user, everyone)
                .query(Long.class).single();
        BigDecimal approved = scoped("SELECT coalesce(sum(r.days), 0) " + APPROVED_IN_YEAR, company, user, everyone)
                .param("year", selected).query(BigDecimal.class).single();

        List<Absence> absentToday = scoped(ABSENCES + """
                 AND r.status = 'APPROUVEE' AND :today BETWEEN r.start_date AND r.end_date
                ORDER BY r.end_date, employee""", company, user, everyone)
                .param("today", today).query(Absence.class).list();
        List<Absence> upcoming = scoped(ABSENCES + """
                 AND r.status IN ('APPROUVEE', 'EN_ATTENTE') AND r.start_date > :today AND r.start_date <= :until
                ORDER BY r.start_date, employee LIMIT 50""", company, user, everyone)
                .param("today", today).param("until", today.plusDays(UPCOMING_DAYS)).query(Absence.class).list();

        List<Total> byDepartment = scoped("SELECT d.name, sum(r.days) AS days " + APPROVED_IN_YEAR
                + "GROUP BY d.id, d.name ORDER BY days DESC, d.name", company, user, everyone)
                .param("year", selected).query(Total.class).list();
        List<Total> byType = scoped("SELECT t.name, sum(r.days) AS days " + APPROVED_IN_YEAR
                + "GROUP BY t.id, t.name ORDER BY days DESC, t.name", company, user, everyone)
                .param("year", selected).query(Total.class).list();
        List<MonthTotal> byMonth = scoped("SELECT extract(month FROM r.start_date)::int AS month, sum(r.days) AS days "
                + APPROVED_IN_YEAR + "GROUP BY 1 ORDER BY 1", company, user, everyone)
                .param("year", selected).query(MonthTotal.class).list();

        return new Dashboard(everyone ? "COMPANY" : "TEAM", selected, headcount, pending, approved, absentToday,
                upcoming, byDepartment, byType, byMonth);
    }

    private JdbcClient.StatementSpec scoped(String sql, UUID company, UUID user, boolean everyone) {
        return jdbc.sql(sql).param("company", company).param("user", user).param("everyone", everyone);
    }
}
