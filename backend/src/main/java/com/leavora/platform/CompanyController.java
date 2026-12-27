package com.leavora.platform;

import com.leavora.common.Api;
import com.leavora.notification.Journal;
import com.leavora.security.Accounts;
import com.leavora.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.ZoneId;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Le Super Admin gère les entreprises, sans accès à leurs données RH. */
@RestController
@RequestMapping("/api/v1/platform/companies")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Transactional
class CompanyController {
    private final JdbcClient jdbc;
    private final Accounts accounts;
    private final Journal journal;

    CompanyController(JdbcClient jdbc, Accounts accounts, Journal journal) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.journal = journal;
    }

    record CompanyRequest(@NotBlank @Size(max = 160) String name, @Pattern(regexp = "[A-Z]{2}") String country,
                          String timezone, @NotBlank @Email String adminEmail) {
    }

    record StatusRequest(@NotBlank @Pattern(regexp = "ACTIVE|SUSPENDED") String status) {
    }

    record Company(UUID id, String name, String country, String timezone, String status, OffsetDateTime createdAt,
                   long users) {
    }

    record Created(UUID id) {
    }

    @GetMapping
    List<Company> list() {
        return jdbc.sql("""
                        SELECT c.id, c.name, c.country, c.timezone, c.status, c.created_at,
                               (SELECT count(*) FROM users u WHERE u.company_id = c.id) AS users
                        FROM companies c ORDER BY c.name""")
                .query(Company.class)
                .list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Created create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CompanyRequest body) {
        String zone = body.timezone() == null ? "Africa/Casablanca" : body.timezone();
        if (!ZoneId.getAvailableZoneIds().contains(zone)) {
            throw Api.unprocessable("Fuseau horaire inconnu");
        }
        UUID id = jdbc.sql("INSERT INTO companies (name, country, timezone) VALUES (?, ?, ?) RETURNING id")
                .params(body.name().strip(), body.country() == null ? "MA" : body.country(), zone)
                .query(UUID.class)
                .single();
        accounts.invite(id, body.adminEmail(), Set.of("COMPANY_ADMIN"));
        journal.audit(id, Tenant.userId(jwt), "CREATED", "company", id);
        return new Created(id);
    }

    @PutMapping("/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void status(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody StatusRequest body) {
        if (jdbc.sql("UPDATE companies SET status = ? WHERE id = ?").params(body.status(), id).update() == 0) {
            throw Api.notFound();
        }
        if (body.status().equals("SUSPENDED")) {
            jdbc.sql("""
                    UPDATE refresh_tokens SET revoked_at = now()
                    WHERE revoked_at IS NULL AND user_id IN (SELECT id FROM users WHERE company_id = ?)""")
                    .param(id).update();
        }
        journal.audit(id, Tenant.userId(jwt), body.status(), "company", id);
    }
}
