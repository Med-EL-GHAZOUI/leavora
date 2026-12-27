package com.leavora.notification;

import com.leavora.security.Tenant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class NotificationController {
    private final JdbcClient jdbc;

    NotificationController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Notification(UUID id, String type, UUID requestId, OffsetDateTime createdAt) {
    }

    @GetMapping("/api/v1/notifications")
    List<Notification> mine(@AuthenticationPrincipal Jwt jwt) {
        return jdbc.sql("""
                        SELECT id, type, (payload ->> 'requestId')::uuid AS request_id, created_at
                        FROM notifications
                        WHERE company_id = ? AND user_id = ?
                        ORDER BY created_at DESC LIMIT 50""")
                .params(Tenant.companyId(jwt), Tenant.userId(jwt))
                .query(Notification.class)
                .list();
    }
}
