package com.leavora.security;

import com.leavora.common.Api;
import com.leavora.notification.Mailer;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Création de comptes, invitations et mots de passe. */
@Service
@Transactional
public class Accounts {
    private static final Duration INVITE_LIFETIME = Duration.ofDays(3);
    private static final Duration RESET_LIFETIME = Duration.ofMinutes(30);

    private final JdbcClient jdbc;
    private final PasswordEncoder passwords;
    private final Mailer mailer;
    private final Clock clock;
    private final String webUrl;

    Accounts(JdbcClient jdbc, PasswordEncoder passwords, Mailer mailer, Clock clock,
             @Value("${leavora.web-url}") String webUrl) {
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.mailer = mailer;
        this.clock = clock;
        this.webUrl = webUrl;
    }

    /** Le compte n'a pas de mot de passe utilisable tant que l'invitation n'est pas acceptée. */
    public UUID invite(UUID company, String email, Set<String> roles) {
        boolean taken = jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE lower(email) = lower(?))")
                .param(email).query(Boolean.class).single();
        if (taken) {
            throw Api.conflict("Cette adresse a déjà un compte");
        }
        UUID id = jdbc.sql("INSERT INTO users (company_id, email, password_hash) VALUES (?, ?, ?) RETURNING id")
                .params(company, email, passwords.encode(Secrets.newToken()))
                .query(UUID.class).single();
        setRoles(id, roles);
        sendInvitation(id, email);
        return id;
    }

    public void sendInvitation(UUID user, String email) {
        send(user, email, "INVITE", INVITE_LIFETIME, "Votre invitation Leavora",
                "Un compte Leavora a été créé pour vous. Choisissez votre mot de passe (lien valable 3 jours) :");
    }

    public void setRoles(UUID user, Set<String> roles) {
        jdbc.sql("DELETE FROM user_roles WHERE user_id = ?").param(user).update();
        roles.forEach(role -> jdbc.sql("INSERT INTO user_roles (user_id, role) VALUES (?, ?)")
                .params(user, role).update());
    }

    void forgot(String email) {
        record Target(UUID id, String email) {
        }
        jdbc.sql("""
                        SELECT u.id, u.email FROM users u LEFT JOIN companies c ON c.id = u.company_id
                        WHERE lower(u.email) = lower(?) AND u.active AND (c.id IS NULL OR c.status = 'ACTIVE')""")
                .param(email)
                .query(Target.class)
                .optional()
                .ifPresent(user -> send(user.id(), user.email(), "RESET", RESET_LIFETIME,
                        "Réinitialiser votre mot de passe Leavora",
                        "Pour choisir un nouveau mot de passe (lien valable 30 minutes) :"));
    }

    /** Sert à l'invitation comme à la réinitialisation ; ferme toutes les sessions ouvertes. */
    void choosePassword(String token, String password) {
        checkPassword(password);
        UUID user = jdbc.sql("""
                        UPDATE password_tokens SET used_at = :now
                        WHERE token_hash = :hash AND used_at IS NULL AND expires_at > :now
                        RETURNING user_id""")
                .param("now", OffsetDateTime.now(clock))
                .param("hash", Secrets.hash(token))
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> Api.unprocessable("Lien invalide ou expiré"));
        jdbc.sql("UPDATE users SET password_hash = ? WHERE id = ?").params(passwords.encode(password), user).update();
        jdbc.sql("DELETE FROM password_tokens WHERE user_id = ? AND used_at IS NULL").param(user).update();
        endSessions(user);
    }

    public void endSessions(UUID user) {
        jdbc.sql("UPDATE refresh_tokens SET revoked_at = now() WHERE user_id = ? AND revoked_at IS NULL")
                .param(user).update();
    }

    /** BCrypt ignore tout ce qui dépasse 72 octets. */
    public static void checkPassword(String password) {
        if (password.length() < 10 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw Api.unprocessable("Le mot de passe doit faire au moins 10 caractères et au plus 72 octets");
        }
    }

    private void send(UUID user, String email, String purpose, Duration lifetime, String subject, String intro) {
        String token = Secrets.newToken();
        jdbc.sql("DELETE FROM password_tokens WHERE user_id = ? AND used_at IS NULL").param(user).update();
        jdbc.sql("INSERT INTO password_tokens (token_hash, user_id, purpose, expires_at) VALUES (?, ?, ?, ?)")
                .params(Secrets.hash(token), user, purpose, OffsetDateTime.now(clock).plus(lifetime))
                .update();
        // le jeton est dans le fragment : il n'atteint ni les journaux du serveur web ni l'en-tête Referer
        String body = intro + "\n\n" + webUrl + "/mot-de-passe#token=" + token;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                mailer.send(email, subject, body);
            }
        });
    }
}
