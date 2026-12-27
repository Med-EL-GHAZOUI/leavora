package com.leavora.organization;

import com.leavora.common.Api;
import com.leavora.notification.Journal;
import com.leavora.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/departments")
@PreAuthorize("hasAnyRole('HR', 'COMPANY_ADMIN')")
@Transactional
class DepartmentController {
    private final JdbcClient jdbc;
    private final Journal journal;

    DepartmentController(JdbcClient jdbc, Journal journal) {
        this.jdbc = jdbc;
        this.journal = journal;
    }

    record DepartmentRequest(@NotBlank @Size(max = 120) String name, UUID headEmployeeId, @Min(0) int minPresent) {
    }

    record Department(UUID id, String name, UUID headEmployeeId, int minPresent, boolean active) {
    }

    @GetMapping
    List<Department> list(@AuthenticationPrincipal Jwt jwt) {
        return jdbc.sql("""
                        SELECT id, name, head_employee_id, min_present, active FROM departments
                        WHERE company_id = ? ORDER BY name""")
                .param(Tenant.companyId(jwt))
                .query(Department.class)
                .list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Department create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DepartmentRequest body) {
        UUID company = Tenant.companyId(jwt);
        UUID id = jdbc.sql("""
                        INSERT INTO departments (company_id, name, head_employee_id, min_present)
                        VALUES (?, ?, ?, ?) RETURNING id""")
                .params(company, body.name().strip(), body.headEmployeeId(), body.minPresent())
                .query(UUID.class)
                .single();
        journal.audit(company, Tenant.userId(jwt), "CREATED", "department", id);
        return new Department(id, body.name().strip(), body.headEmployeeId(), body.minPresent(), true);
    }

    @PutMapping("/{id}")
    Department update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                      @Valid @RequestBody DepartmentRequest body) {
        UUID company = Tenant.companyId(jwt);
        Department updated = jdbc.sql("""
                        UPDATE departments SET name = ?, head_employee_id = ?, min_present = ?
                        WHERE id = ? AND company_id = ?
                        RETURNING id, name, head_employee_id, min_present, active""")
                .params(body.name().strip(), body.headEmployeeId(), body.minPresent(), id, company)
                .query(Department.class)
                .optional()
                .orElseThrow(Api::notFound);
        journal.audit(company, Tenant.userId(jwt), "UPDATED", "department", id);
        return updated;
    }

    /** Désactivation : l'historique reste rattaché au département. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deactivate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        UUID company = Tenant.companyId(jwt);
        jdbc.sql("SELECT id FROM departments WHERE id = ? AND company_id = ? FOR UPDATE")
                .params(id, company).query(UUID.class).optional().orElseThrow(Api::notFound);
        boolean staffed = jdbc.sql("SELECT EXISTS (SELECT 1 FROM employees WHERE department_id = ? AND status = 'ACTIVE')")
                .param(id).query(Boolean.class).single();
        if (staffed) {
            throw Api.conflict("Ce département compte encore des employés actifs");
        }
        jdbc.sql("UPDATE departments SET active = false WHERE id = ?").param(id).update();
        journal.audit(company, Tenant.userId(jwt), "DEACTIVATED", "department", id);
    }
}
