package com.leavora.notification;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Envoie les notifications déjà validées en base : un envoi lent ou en panne ne bloque jamais
 * la demande de congé. Cinq essais espacés de 5 minutes ; rien au-delà d'un jour d'ancienneté.
 */
@Component
class Dispatcher {
    private static final Logger log = LoggerFactory.getLogger(Dispatcher.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JdbcClient jdbc;
    private final EmailGateway email;
    private final PushGateway push;

    Dispatcher(JdbcClient jdbc, EmailGateway email, PushGateway push) {
        this.jdbc = jdbc;
        this.email = email;
        this.push = push;
    }

    private record Pending(UUID id, UUID userId, String type, String recipient, String employee,
                           LocalDate startDate, LocalDate endDate) {
    }

    @Scheduled(fixedDelayString = "${leavora.notifications.delay}")
    void dispatch() {
        if (email.enabled()) {
            for (Pending pending : claim("email")) {
                attempt("email", pending, () -> email.send(pending.recipient(), message(pending)));
            }
        }
        if (push.enabled()) {
            for (Pending pending : claim("push")) {
                attempt("push", pending, () -> pushToDevices(pending));
            }
        }
    }

    private void pushToDevices(Pending pending) {
        List<String> tokens = jdbc.sql("SELECT token FROM device_tokens WHERE user_id = ?")
                .param(pending.userId())
                .query(String.class)
                .list();
        for (String token : tokens) {
            if (!push.send(token, message(pending))) {
                jdbc.sql("DELETE FROM device_tokens WHERE token = ?").param(token).update();
            }
        }
    }

    /** Réserve un lot ; « channel » vaut toujours « email » ou « push », jamais une saisie. */
    private List<Pending> claim(String channel) {
        return jdbc.sql("""
                        WITH claimed AS (
                          UPDATE notifications SET %1$s_attempts = %1$s_attempts + 1,
                                 %1$s_next_at = now() + interval '5 minutes'
                          WHERE id IN (
                            SELECT id FROM notifications
                            WHERE %1$s_sent_at IS NULL AND %1$s_attempts < 5 AND %1$s_next_at <= now()
                              AND created_at > now() - interval '1 day'
                            ORDER BY created_at LIMIT 20 FOR UPDATE SKIP LOCKED)
                          RETURNING id, user_id, type, payload)
                        SELECT c.id, c.user_id, c.type, u.email AS recipient,
                               e.first_name || ' ' || e.last_name AS employee, r.start_date, r.end_date
                        FROM claimed c
                        JOIN users u ON u.id = c.user_id AND u.active
                        JOIN leave_requests r ON r.id = (c.payload ->> 'requestId')::uuid
                        JOIN employees e ON e.id = r.employee_id
                        """.formatted(channel))
                .query(Pending.class)
                .list();
    }

    private void attempt(String channel, Pending pending, Runnable send) {
        try {
            send.run();
            jdbc.sql("UPDATE notifications SET " + channel + "_sent_at = now() WHERE id = ?")
                    .param(pending.id())
                    .update();
        } catch (RuntimeException e) {
            log.warn("Notification {} : envoi {} échoué ({})", pending.id(), channel, e.getMessage());
        }
    }

    private static Message message(Pending pending) {
        String period = "du " + DATE.format(pending.startDate()) + " au " + DATE.format(pending.endDate());
        return switch (pending.type()) {
            case "APPROVAL_REQUIRED" -> new Message("Demande de congé à valider",
                    pending.employee() + " demande un congé " + period + ".");
            case "REQUEST_APPROVED" -> new Message("Congé approuvé", "Votre congé " + period + " est approuvé.");
            case "REQUEST_REJECTED" -> new Message("Congé refusé", "Votre demande de congé " + period + " est refusée.");
            default -> new Message("Leavora", "Vous avez une nouvelle notification.");
        };
    }
}
