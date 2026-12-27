package com.leavora.organization;

import com.leavora.common.Api;
import com.leavora.notification.Journal;
import com.leavora.security.Accounts;
import com.leavora.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasAnyRole('HR', 'COMPANY_ADMIN')")
@Transactional
class UserController {
    private final JdbcClient jdbc;
    private final Accounts accounts;
    private final UserService users;
    private final Journal journal;

    UserController(JdbcClient jdbc, Accounts accounts, UserService users, Journal journal) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.users = users;
        this.journal = journal;
    }

    record Invitation(@NotBlank @Email String email, @NotNull Set<String> roles, UUID employeeId) {
    }

    record RolesRequest(@NotNull Set<String> roles) {
    }

    record ActiveRequest(boolean active) {
    }

    record Created(UUID id) {
    }

    record User(UUID id, String email, boolean active, UUID employeeId, String roles) {
    }

    @GetMapping
    List<User> list(@AuthenticationPrincipal Jwt jwt) {
        return jdbc.sql("""
                        SELECT u.id, u.email, u.active, e.id AS employee_id,
                               (SELECT string_agg(r.role, ',' ORDER BY r.role) FROM user_roles r WHERE r.user_id = u.id) AS roles
                        FROM users u LEFT JOIN employees e ON e.user_id = u.id
                        WHERE u.company_id = ? ORDER BY u.email""")
                .param(Tenant.companyId(jwt))
                .query(User.class)
                .list();
    }

    @PostMapping("/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    Created invite(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Invitation body) {
        UUID company = Tenant.companyId(jwt);
        users.checkGrant(jwt, body.roles());
        UUID id = accounts.invite(company, body.email(), body.roles());
        if (body.employeeId() != null) {
            int linked = jdbc.sql("UPDATE employees SET user_id = ? WHERE id = ? AND company_id = ? AND user_id IS NULL")
                    .params(id, body.employeeId(), company)
                    .update();
            if (linked == 0) {
                throw Api.unprocessable("Fiche employé inconnue ou déjà reliée à un compte");
            }
        }
        journal.audit(company, Tenant.userId(jwt), "INVITED", "user", id);
        return new Created(id);
    }

    @PostMapping("/{id}/invitation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resend(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        users.checkManage(jwt, Tenant.companyId(jwt), id);
        String email = jdbc.sql("SELECT email FROM users WHERE id = ? AND active").param(id)
                .query(String.class).optional().orElseThrow(() -> Api.unprocessable("Compte désactivé"));
        accounts.sendInvitation(id, email);
    }

    @PutMapping("/{id}/roles")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void roles(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody RolesRequest body) {
        UUID company = Tenant.companyId(jwt);
        users.checkManage(jwt, company, id);
        users.checkGrant(jwt, body.roles());
        accounts.setRoles(id, body.roles());
        accounts.endSessions(id);
        journal.audit(company, Tenant.userId(jwt), "ROLES_CHANGED", "user", id);
    }

    @PutMapping("/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void active(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ActiveRequest body) {
        UUID company = Tenant.companyId(jwt);
        users.checkManage(jwt, company, id);
        jdbc.sql("UPDATE users SET active = ? WHERE id = ?").params(body.active(), id).update();
        if (!body.active()) {
            accounts.endSessions(id);
        }
        journal.audit(company, Tenant.userId(jwt), body.active() ? "ACTIVATED" : "DEACTIVATED", "user", id);
    }
}
