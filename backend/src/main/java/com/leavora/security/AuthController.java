package com.leavora.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    record LoginRequest(@NotBlank @Email String email, @NotBlank @Size(max = 72) String password) {
    }

    record TokenResponse(String accessToken, long expiresInSeconds) {
    }

    private record Account(UUID id, UUID companyId, String passwordHash) {
    }

    private final JdbcClient jdbc;
    private final PasswordEncoder passwords;
    private final JwtEncoder encoder;
    private final JwtProperties properties;
    /** Comparé quand l'e-mail est inconnu, pour que la réponse prenne le même temps. */
    private final String dummyHash;

    AuthController(JdbcClient jdbc, PasswordEncoder passwords, JwtEncoder encoder, JwtProperties properties) {
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.encoder = encoder;
        this.properties = properties;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    @PostMapping("/login")
    TokenResponse login(@Valid @RequestBody LoginRequest request) {
        var account = jdbc.sql("""
                        SELECT u.id, u.company_id, u.password_hash
                        FROM users u LEFT JOIN companies c ON c.id = u.company_id
                        WHERE lower(u.email) = lower(:email) AND u.active
                          AND (c.id IS NULL OR c.status = 'ACTIVE')""")
                .param("email", request.email())
                .query(Account.class)
                .optional();
        String hash = account.map(Account::passwordHash).orElse(dummyHash);
        if (!passwords.matches(request.password(), hash) || account.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Identifiants invalides");
        }
        return issue(account.get());
    }

    private TokenResponse issue(Account account) {
        List<String> roles = jdbc.sql("SELECT role FROM user_roles WHERE user_id = :id")
                .param("id", account.id())
                .query(String.class)
                .list();
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .subject(account.id().toString())
                .issuedAt(now)
                .expiresAt(now.plus(properties.lifetime()))
                .claim("roles", roles);
        if (account.companyId() != null) {
            claims.claim("companyId", account.companyId().toString());
        }
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new TokenResponse(token, properties.lifetime().toSeconds());
    }
}
