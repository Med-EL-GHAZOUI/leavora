package com.leavora.organization;

import com.leavora.common.Api;
import com.leavora.notification.Journal;
import com.leavora.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Une modification ne recalcule pas les demandes déjà envoyées. */
@RestController
@RequestMapping("/api/v1/holidays")
@Transactional
class HolidayController {
    private final JdbcClient jdbc;
    private final Journal journal;

    HolidayController(JdbcClient jdbc, Journal journal) {
        this.jdbc = jdbc;
        this.journal = journal;
    }

    record HolidayRequest(@NotNull LocalDate date, @NotBlank @Size(max = 120) String label) {
    }

    record Holiday(UUID id, LocalDate date, String label) {
    }

    @GetMapping
    List<Holiday> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) Integer year) {
        return jdbc.sql("""
                        SELECT id, date, label FROM holidays
                        WHERE company_id = :company
                          AND (CAST(:year AS int) IS NULL OR extract(year FROM date) = :year)
                        ORDER BY date""")
                .param("company", Tenant.companyId(jwt))
                .param("year", year, java.sql.Types.INTEGER)
                .query(Holiday.class)
                .list();
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('HR', 'COMPANY_ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    Holiday create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody HolidayRequest body) {
        UUID company = Tenant.companyId(jwt);
        UUID id = jdbc.sql("INSERT INTO holidays (company_id, date, label) VALUES (?, ?, ?) RETURNING id")
                .params(company, body.date(), body.label().strip())
                .query(UUID.class)
                .single();
        journal.audit(company, Tenant.userId(jwt), "CREATED", "holiday", id);
        return new Holiday(id, body.date(), body.label().strip());
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR', 'COMPANY_ADMIN')")
    Holiday update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody HolidayRequest body) {
        UUID company = Tenant.companyId(jwt);
        int rows = jdbc.sql("UPDATE holidays SET date = ?, label = ? WHERE id = ? AND company_id = ?")
                .params(body.date(), body.label().strip(), id, company)
                .update();
        if (rows == 0) {
            throw Api.notFound();
        }
        journal.audit(company, Tenant.userId(jwt), "UPDATED", "holiday", id);
        return new Holiday(id, body.date(), body.label().strip());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR', 'COMPANY_ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        UUID company = Tenant.companyId(jwt);
        if (jdbc.sql("DELETE FROM holidays WHERE id = ? AND company_id = ?").params(id, company).update() == 0) {
            throw Api.notFound();
        }
        journal.audit(company, Tenant.userId(jwt), "DELETED", "holiday", id);
    }
}
