package com.leavora.leave;

import com.leavora.common.Api;
import com.leavora.notification.Journal;
import com.leavora.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** La lecture (types actifs) reste dans LeaveController. */
@RestController
@RequestMapping("/api/v1/leave-types")
@PreAuthorize("hasAnyRole('HR', 'COMPANY_ADMIN')")
@Transactional
class LeaveTypeController {
    private final JdbcClient jdbc;
    private final Journal journal;

    LeaveTypeController(JdbcClient jdbc, Journal journal) {
        this.jdbc = jdbc;
        this.journal = journal;
    }

    record NewType(@NotBlank @Pattern(regexp = "[A-Z0-9_]{2,30}") String code, @NotBlank @Size(max = 120) String name,
                   boolean deductsBalance, boolean requiresAttachment) {
    }

    /** deductsBalance ne change pas : les demandes en cours ont déjà réservé, ou non, des jours. */
    record TypeUpdate(@NotBlank @Size(max = 120) String name, boolean requiresAttachment, boolean active) {
    }

    record Type(UUID id, String code, String name, boolean deductsBalance, boolean requiresAttachment,
                boolean active) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Type create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody NewType body) {
        UUID company = Tenant.companyId(jwt);
        Type type = jdbc.sql("""
                        INSERT INTO leave_types (company_id, code, name, deducts_balance, requires_attachment)
                        VALUES (?, ?, ?, ?, ?)
                        RETURNING id, code, name, deducts_balance, requires_attachment, active""")
                .params(company, body.code(), body.name().strip(), body.deductsBalance(), body.requiresAttachment())
                .query(Type.class)
                .single();
        journal.audit(company, Tenant.userId(jwt), "CREATED", "leave_type", type.id());
        return type;
    }

    @PutMapping("/{id}")
    Type update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody TypeUpdate body) {
        UUID company = Tenant.companyId(jwt);
        Type type = jdbc.sql("""
                        UPDATE leave_types SET name = ?, requires_attachment = ?, active = ?
                        WHERE id = ? AND company_id = ?
                        RETURNING id, code, name, deducts_balance, requires_attachment, active""")
                .params(body.name().strip(), body.requiresAttachment(), body.active(), id, company)
                .query(Type.class)
                .optional()
                .orElseThrow(Api::notFound);
        journal.audit(company, Tenant.userId(jwt), "UPDATED", "leave_type", id);
        return type;
    }
}
