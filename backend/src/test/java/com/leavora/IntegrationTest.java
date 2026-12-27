package com.leavora;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leavora.notification.Mailer;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Base commune : vraie base PostgreSQL, horloge pilotée, données de démonstration remises à neuf. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(IntegrationTest.Time.class)
abstract class IntegrationTest {
    static final Instant START = Instant.parse("2027-06-01T09:00:00Z");
    static final String PASSWORD = UUID.randomUUID().toString();
    static final Path UPLOADS = temporaryDirectory();
    private static final EmbeddedPostgres POSTGRES = start();

    static class TestClock extends Clock {
        volatile Instant now = START;

        @Override
        public ZoneId getZone() {
            return ZoneId.of("Africa/Casablanca");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @TestConfiguration
    static class Time {
        @Bean
        @Primary
        TestClock testClock() {
            return new TestClock();
        }
    }

    private static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.builder().setPGStartupWait(Duration.ofSeconds(90)).start();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Path temporaryDirectory() {
        try {
            return Files.createTempDirectory("leavora-uploads");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("leavora.jwt.secret", () -> UUID.randomUUID() + "-" + UUID.randomUUID());
        registry.add("leavora.demo-password", () -> PASSWORD);
        registry.add("leavora.upload-dir", UPLOADS::toString);
        registry.add("leavora.accrual-cron", () -> "-");
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired ObjectMapper json;
    @Autowired TestClock clock;
    @Autowired @Qualifier("demoDataSeeder") ApplicationRunner seeder;
    @MockitoBean Mailer mailer;

    record Reply(int status, JsonNode body) {
        String text(String field) {
            return body.get(field).asText();
        }
    }

    @BeforeEach
    void freshData() throws Exception {
        clock.now = START;
        jdbc.sql("TRUNCATE companies, users, login_attempts CASCADE").update();
        seeder.run(null);
    }

    Reply send(String bearer, MockHttpServletRequestBuilder request, String body) throws Exception {
        if (bearer != null) {
            request.header("Authorization", bearer);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        var response = mvc.perform(request).andReturn().getResponse();
        String text = response.getContentAsString();
        return new Reply(response.getStatus(), text.isBlank() || !text.strip().matches("(?s)[\\[{].*")
                ? null : json.readTree(text));
    }

    Reply fetch(String bearer, String path) throws Exception {
        return send(bearer, get(path), null);
    }

    Reply create(String bearer, String path, String body, Object... values) throws Exception {
        return send(bearer, post(path), body == null ? null : body.replace('\'', '"').formatted(values));
    }

    Reply replace(String bearer, String path, String body, Object... values) throws Exception {
        return send(bearer, put(path), body.replace('\'', '"').formatted(values));
    }

    Reply login(String email, String password) throws Exception {
        return create(null, "/api/v1/auth/login", "{'email':'%s','password':'%s'}", email, password);
    }

    String token(String email) throws Exception {
        return "Bearer " + login(email, PASSWORD).text("accessToken");
    }

    /** Lien reçu par e-mail : seul endroit où le jeton apparaît. */
    String mailedToken(String email) {
        var body = ArgumentCaptor.forClass(String.class);
        verify(mailer, atLeastOnce()).send(eq(email), anyString(), body.capture());
        String last = body.getValue();
        return last.substring(last.indexOf("#token=") + 7).strip();
    }

    /** Accepte l'invitation puis se connecte. */
    String join(String email) throws Exception {
        assertThat(create(null, "/api/v1/auth/password/reset", "{'token':'%s','password':'%s'}",
                mailedToken(email), PASSWORD).status()).isEqualTo(204);
        return token(email);
    }

    UUID id(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query(UUID.class).single();
    }

    UUID employee(String matricule) {
        return id("SELECT id FROM employees WHERE matricule = ?", matricule);
    }

    UUID type(String code) {
        return id("SELECT id FROM leave_types WHERE code = ?", code);
    }

    Reply submit(String bearer, String type, String from, String to) throws Exception {
        return create(bearer, "/api/v1/leave-requests", "{'leaveTypeId':'%s','startDate':'%s','endDate':'%s'}",
                type(type), from, to);
    }

    String approvalFor(String bearer) throws Exception {
        return fetch(bearer, "/api/v1/approvals").body().get(0).get("approvalId").asText();
    }

    /** « pris/en attente » du congé annuel. */
    String balance(String matricule) {
        return jdbc.sql("""
                SELECT b.taken::int || '/' || b.pending::int FROM leave_balances b
                JOIN employees e ON e.id = b.employee_id WHERE e.matricule = ? AND b.year = 2027""")
                .param(matricule).query(String.class).single();
    }
}
