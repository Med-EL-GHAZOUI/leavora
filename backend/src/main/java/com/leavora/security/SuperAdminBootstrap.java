package com.leavora.security;

import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Crée le premier Super Admin à partir de l'environnement ; sans effet s'il en existe déjà un. */
@Component
public class SuperAdminBootstrap implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(SuperAdminBootstrap.class);

    private final JdbcClient jdbc;
    private final PasswordEncoder passwords;
    private final Accounts accounts;
    private final String email;
    private final String password;

    SuperAdminBootstrap(JdbcClient jdbc, PasswordEncoder passwords, Accounts accounts,
                        @Value("${leavora.super-admin.email}") String email,
                        @Value("${leavora.super-admin.password}") String password) {
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.accounts = accounts;
        this.email = email;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) {
            return;
        }
        boolean exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM user_roles WHERE role = 'SUPER_ADMIN')")
                .query(Boolean.class).single();
        if (exists) {
            return;
        }
        Accounts.checkPassword(password);
        UUID id = jdbc.sql("INSERT INTO users (email, password_hash) VALUES (?, ?) RETURNING id")
                .params(email, passwords.encode(password))
                .query(UUID.class).single();
        accounts.setRoles(id, Set.of("SUPER_ADMIN"));
        log.info("Compte Super Admin créé");
    }
}
