package com.leavora.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    record LoginRequest(@NotBlank @Email String email, @NotBlank @Size(max = 72) String password) {
    }

    record RefreshRequest(@NotBlank @Size(max = 100) String refreshToken) {
    }

    record ForgotRequest(@NotBlank @Email String email) {
    }

    record ResetRequest(@NotBlank @Size(max = 100) String token, @NotBlank String password) {
    }

    private record Account(UUID id, String passwordHash) {
    }

    private final JdbcClient jdbc;
    private final PasswordEncoder passwords;
    private final Sessions sessions;
    private final Accounts accounts;
    private final LoginThrottle throttle;
    /** Comparé quand l'e-mail est inconnu, pour que la réponse prenne le même temps. */
    private final String dummyHash;

    AuthController(JdbcClient jdbc, PasswordEncoder passwords, Sessions sessions, Accounts accounts,
                   LoginThrottle throttle) {
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.sessions = sessions;
        this.accounts = accounts;
        this.throttle = throttle;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    @PostMapping("/login")
    Sessions.Tokens login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        String email = request.email().toLowerCase(Locale.ROOT);
        // par adresse réseau, puis par couple adresse/compte : un tiers ne peut pas bloquer le compte d'autrui
        String ip = "ip:" + http.getRemoteAddr();
        String pair = "login:" + http.getRemoteAddr() + ":" + email;
        throttle.hit(ip, 50);
        throttle.hit(pair, 5);
        // toutes adresses confondues : freine une attaque répartie
        throttle.hit("account:" + email, 30);
        var account = jdbc.sql("""
                        SELECT u.id, u.password_hash
                        FROM users u LEFT JOIN companies c ON c.id = u.company_id
                        WHERE lower(u.email) = :email AND u.active
                          AND (c.id IS NULL OR c.status = 'ACTIVE')""")
                .param("email", email)
                .query(Account.class)
                .optional();
        String hash = account.map(Account::passwordHash).orElse(dummyHash);
        if (!passwords.matches(request.password(), hash) || account.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Identifiants invalides");
        }
        throttle.forgive(ip);
        throttle.reset(pair);
        throttle.reset("account:" + email);
        return sessions.open(account.get().id());
    }

    @PostMapping("/refresh")
    Sessions.Tokens refresh(@Valid @RequestBody RefreshRequest request) {
        return sessions.rotate(request.refreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@Valid @RequestBody RefreshRequest request) {
        sessions.close(request.refreshToken());
    }

    /** Même réponse que le compte existe ou non. */
    @PostMapping("/password/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void forgot(@Valid @RequestBody ForgotRequest request, HttpServletRequest http) {
        throttle.hit("forgot-ip:" + http.getRemoteAddr(), 10);
        throttle.hit("forgot:" + request.email().toLowerCase(Locale.ROOT), 3);
        accounts.forgot(request.email());
    }

    @PostMapping("/password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@Valid @RequestBody ResetRequest request) {
        accounts.choosePassword(request.token(), request.password());
    }
}
