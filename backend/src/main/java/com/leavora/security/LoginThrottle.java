package com.leavora.security;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Compte les tentatives AVANT de vérifier le mot de passe, en une seule instruction :
 * des requêtes simultanées ne peuvent pas dépasser la limite.
 * Hors transaction, pour que le compteur reste même quand la requête échoue.
 */
@Component
class LoginThrottle {
    private static final Duration WINDOW = Duration.ofMinutes(15);

    private final JdbcClient jdbc;
    private final Clock clock;

    LoginThrottle(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    void hit(String key, int limit) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        OffsetDateTime expired = now.minus(WINDOW);
        int attempts = jdbc.sql("""
                        INSERT INTO login_attempts AS a (key, attempts, window_start) VALUES (:key, 1, :now)
                        ON CONFLICT (key) DO UPDATE SET
                          attempts = CASE WHEN a.window_start <= :expired THEN 1 ELSE a.attempts + 1 END,
                          window_start = CASE WHEN a.window_start <= :expired THEN :now ELSE a.window_start END
                        RETURNING attempts""")
                .param("key", key)
                .param("now", now)
                .param("expired", expired)
                .query(Integer.class)
                .single();
        if (attempts > limit) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Trop de tentatives, réessayez dans quelques minutes");
        }
    }

    /** Rend la tentative qui vient d'aboutir. */
    void forgive(String key) {
        jdbc.sql("UPDATE login_attempts SET attempts = greatest(attempts - 1, 0) WHERE key = ?").param(key).update();
    }

    void reset(String key) {
        jdbc.sql("DELETE FROM login_attempts WHERE key = ?").param(key).update();
    }
}
