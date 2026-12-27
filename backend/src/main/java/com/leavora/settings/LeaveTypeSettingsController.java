package com.leavora.settings;

import com.leavora.security.Tenant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tous les types, désactivés compris, avec les options que GET /leave-types ne donne pas. */
@RestController
@RequestMapping("/api/v1/settings/leave-types")
class LeaveTypeSettingsController {
    private final JdbcClient jdbc;

    LeaveTypeSettingsController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Type(UUID id, String code, String name, boolean deductsBalance, boolean requiresAttachment,
                boolean active) {
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('HR', 'COMPANY_ADMIN')")
    List<Type> list(@AuthenticationPrincipal Jwt jwt) {
        return jdbc.sql("""
                        SELECT id, code, name, deducts_balance, requires_attachment, active
                        FROM leave_types WHERE company_id = ? ORDER BY name""")
                .param(Tenant.companyId(jwt))
                .query(Type.class)
                .list();
    }
}
