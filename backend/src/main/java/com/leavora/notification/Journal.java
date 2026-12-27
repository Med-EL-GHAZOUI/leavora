package com.leavora.notification;

import java.util.Collection;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Notifications et journal d'audit, écrits dans la transaction de l'opération. */
@Component
public class Journal {
    private final JdbcClient jdbc;

    Journal(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void notify(UUID company, Collection<UUID> users, String type, UUID requestId) {
        users.forEach(user -> jdbc.sql("""
                        INSERT INTO notifications (company_id, user_id, type, payload)
                        VALUES (?, ?, ?, jsonb_build_object('requestId', ?::text))""")
                .params(company, user, type, requestId.toString())
                .update());
    }

    public void audit(UUID company, UUID actor, String action, UUID requestId) {
        jdbc.sql("""
                        INSERT INTO audit_logs (company_id, actor_user_id, action, entity, entity_id)
                        VALUES (?, ?, ?, 'leave_request', ?)""")
                .params(company, actor, action, requestId)
                .update();
    }
}
