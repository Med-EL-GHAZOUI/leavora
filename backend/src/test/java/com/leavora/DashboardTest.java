package com.leavora;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(DashboardTest.FixedTime.class)
class DashboardTest {
    private static final EmbeddedPostgres POSTGRES = start();
    private static final String PASSWORD = UUID.randomUUID().toString();

    @TestConfiguration
    static class FixedTime {
        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(Instant.parse("2027-06-01T09:00:00Z"), ZoneId.of("Africa/Casablanca"));
        }
    }

    private static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.builder().setPGStartupWait(Duration.ofSeconds(90)).start();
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
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired ObjectMapper json;

    @Test
    void eachRoleSeesOnlyItsScope() throws Exception {
        String yasmine = token("yasmine@demo.test");
        String karim = token("karim@demo.test");
        String salma = token("salma@demo.test");
        // Karim est absent aujourd'hui, Yasmine plus tard dans le mois
        approvedLeave("M002", "2027-06-01", "2027-06-02", 2);
        approvedLeave("M003", "2027-06-14", "2027-06-16", 3);

        JsonNode company = dashboard(salma, 200);
        assertThat(company.get("scope").asText()).isEqualTo("COMPANY");
        assertThat(company.get("headcount").asInt()).isEqualTo(3);
        assertThat(company.get("approvedDays").asInt()).isEqualTo(5);
        assertThat(company.get("absentToday")).hasSize(1);
        assertThat(company.get("upcoming")).hasSize(1);
        assertThat(company.get("byDepartment").get(0).get("days").asInt()).isEqualTo(5);
        assertThat(company.get("byMonth").get(0).get("month").asInt()).isEqualTo(6);
        assertThat(company.toString()).doesNotContain("motif confidentiel");

        JsonNode team = dashboard(karim, 200);
        assertThat(team.get("scope").asText()).isEqualTo("TEAM");
        assertThat(team.get("headcount").asInt()).isEqualTo(1);
        assertThat(team.get("approvedDays").asInt()).isEqualTo(3);
        assertThat(team.get("absentToday")).isEmpty();

        dashboard(yasmine, 403);
        send(salma, get("/api/v1/settings/leave-types"), 200);
        send(karim, get("/api/v1/settings/leave-types"), 403);
    }

    private void approvedLeave(String matricule, String from, String to, int days) {
        jdbc.sql("""
                        INSERT INTO leave_requests (company_id, employee_id, leave_type_id, policy_id, start_date,
                                                    end_date, days, reason, status)
                        SELECT e.company_id, e.id, p.leave_type_id, p.id, CAST(? AS date), CAST(? AS date), ?,
                               'motif confidentiel', 'APPROUVEE'
                        FROM employees e
                        JOIN leave_policies p ON p.company_id = e.company_id
                        JOIN leave_types t ON t.id = p.leave_type_id AND t.code = 'ANNUAL'
                        WHERE e.matricule = ?""")
                .params(from, to, days, matricule)
                .update();
    }

    private JsonNode dashboard(String bearer, int expected) throws Exception {
        return send(bearer, get("/api/v1/dashboard"), expected);
    }

    private String token(String email) throws Exception {
        var login = post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD));
        return "Bearer " + send(null, login, 200).get("accessToken").asText();
    }

    private JsonNode send(String bearer, MockHttpServletRequestBuilder request, int expected) throws Exception {
        if (bearer != null) {
            request.header("Authorization", bearer);
        }
        var response = mvc.perform(request).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(expected);
        String body = response.getContentAsString();
        return body.startsWith("{") ? json.readTree(body) : null;
    }
}
