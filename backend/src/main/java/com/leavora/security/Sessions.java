package com.leavora.security;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Jeton d'accès court et jeton de rafraîchissement à usage unique. */
@Service
class Sessions {

    record Tokens(String accessToken, long expiresInSeconds, String refreshToken) {
    }

    private record Refresh(UUID id, UUID userId, UUID familyId, boolean revoked, boolean expired) {
    }

    private final JdbcClient jdbc;
    private final JwtEncoder encoder;
    private final JwtProperties properties;
    private final Clock clock;

    Sessions(JdbcClient jdbc, JwtEncoder encoder, JwtProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public Tokens open(UUID user) {
        return issue(user, UUID.randomUUID());
    }

    /** noRollbackFor : la révocation d'une famille compromise doit être enregistrée malgré le 401. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Tokens rotate(String token) {
        Refresh refresh = jdbc.sql("""
                        SELECT id, user_id, family_id, revoked_at IS NOT NULL AS revoked, expires_at <= :now AS expired
                        FROM refresh_tokens WHERE token_hash = :hash FOR UPDATE""")
                .param("now", OffsetDateTime.now(clock))
                .param("hash", Secrets.hash(token))
                .query(Refresh.class)
                .optional()
                .orElseThrow(Sessions::invalid);
        if (refresh.revoked()) {
            // un jeton déjà utilisé qui revient a peut-être été volé : toute la session tombe
            revoke(refresh.familyId());
            throw invalid();
        }
        if (refresh.expired()) {
            throw invalid();
        }
        jdbc.sql("UPDATE refresh_tokens SET revoked_at = now() WHERE id = ?").param(refresh.id()).update();
        return issue(refresh.userId(), refresh.familyId());
    }

    @Transactional
    public void close(String token) {
        jdbc.sql("SELECT family_id FROM refresh_tokens WHERE token_hash = ?")
                .param(Secrets.hash(token))
                .query(UUID.class)
                .optional()
                .ifPresent(this::revoke);
    }

    /** Jetons expirés et compteurs de tentatives anciens. */
    @Scheduled(cron = "${leavora.accrual-cron}", zone = "Africa/Casablanca")
    @Transactional
    void purge() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        jdbc.sql("DELETE FROM refresh_tokens WHERE expires_at < ?").param(now).update();
        jdbc.sql("DELETE FROM password_tokens WHERE expires_at < ?").param(now).update();
        jdbc.sql("DELETE FROM login_attempts WHERE window_start < ?").param(now.minusDays(1)).update();
    }

    private void revoke(UUID family) {
        jdbc.sql("UPDATE refresh_tokens SET revoked_at = now() WHERE family_id = ? AND revoked_at IS NULL")
                .param(family).update();
    }

    private Tokens issue(UUID user, UUID family) {
        record Holder(UUID companyId) {
        }
        Holder holder = jdbc.sql("""
                        SELECT u.company_id FROM users u LEFT JOIN companies c ON c.id = u.company_id
                        WHERE u.id = ? AND u.active AND (c.id IS NULL OR c.status = 'ACTIVE')""")
                .param(user)
                .query(Holder.class)
                .optional()
                .orElseThrow(Sessions::invalid);
        List<String> roles = jdbc.sql("SELECT role FROM user_roles WHERE user_id = ?")
                .param(user).query(String.class).list();
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .subject(user.toString())
                .issuedAt(now)
                .expiresAt(now.plus(properties.lifetime()))
                .claim("roles", roles);
        if (holder.companyId() != null) {
            claims.claim("companyId", holder.companyId().toString());
        }
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        String access = encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        String refresh = Secrets.newToken();
        jdbc.sql("INSERT INTO refresh_tokens (user_id, family_id, token_hash, expires_at) VALUES (?, ?, ?, ?)")
                .params(user, family, Secrets.hash(refresh),
                        OffsetDateTime.now(clock).plus(properties.refreshLifetime()))
                .update();
        return new Tokens(access, properties.lifetime().toSeconds(), refresh);
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session expirée, reconnectez-vous");
    }
}
