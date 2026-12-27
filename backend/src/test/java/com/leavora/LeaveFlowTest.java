package com.leavora;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.time.Duration;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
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
@Import(LeaveFlowTest.FixedTime.class)
class LeaveFlowTest {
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

    private String yasmine;
    private String karim;
    private String salma;

    private record Reply(int status, JsonNode body) {
    }

    @BeforeEach
    void reset() throws Exception {
        for (String table : new String[] {"approval_actions", "approval_instances", "leave_balance_transactions",
                "notifications", "audit_logs", "leave_requests", "delegations"}) {
            jdbc.sql("DELETE FROM " + table).update();
        }
        jdbc.sql("UPDATE leave_balances SET taken = 0, pending = 0").update();
        yasmine = token("yasmine@demo.test");
        karim = token("karim@demo.test");
        salma = token("salma@demo.test");
    }

    private String token(String email) throws Exception {
        var reply = send(null, post("/api/v1/auth/login"),
                "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD));
        return "Bearer " + reply.body().get("accessToken").asText();
    }

    private Reply send(String bearer, MockHttpServletRequestBuilder request, String body) throws Exception {
        if (bearer != null) {
            request.header("Authorization", bearer);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        var response = mvc.perform(request).andReturn().getResponse();
        String text = response.getContentAsString();
        return new Reply(response.getStatus(), text.isBlank() ? null : json.readTree(text));
    }

    private Reply submit(String bearer, String type, String from, String to) throws Exception {
        UUID typeId = jdbc.sql("SELECT id FROM leave_types WHERE code = ?").param(type).query(UUID.class).single();
        return send(bearer, post("/api/v1/leave-requests"),
                "{\"leaveTypeId\":\"%s\",\"startDate\":\"%s\",\"endDate\":\"%s\"}".formatted(typeId, from, to));
    }

    private String approvalFor(String bearer) throws Exception {
        return send(bearer, get("/api/v1/approvals"), null).body().get(0).get("approvalId").asText();
    }

    private int decide(String bearer, String approval, String action, String comment) throws Exception {
        String body = comment == null ? null : "{\"comment\":\"%s\"}".formatted(comment);
        return send(bearer, post("/api/v1/approvals/" + approval + "/" + action), body).status();
    }

    /** « acquis / pris / en attente » du congé annuel de Yasmine. */
    private String balance() {
        return jdbc.sql("""
                SELECT b.taken::int || '/' || b.pending::int FROM leave_balances b
                JOIN employees e ON e.id = b.employee_id WHERE e.matricule = 'M003'""").query(String.class).single();
    }

    @Test
    void reservesThenDebitsAfterManagerAndHr() throws Exception {
        var created = submit(yasmine, "ANNUAL", "2027-08-18", "2027-08-24");
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.body().get("days").asInt()).isEqualTo(4);
        assertThat(balance()).isEqualTo("0/4");

        String approval = approvalFor(karim);
        assertThat(send(salma, get("/api/v1/approvals"), null).body()).isEmpty();
        assertThat(decide(salma, approval, "approve", null)).isEqualTo(403);
        assertThat(decide(karim, approval, "approve", null)).isEqualTo(204);
        assertThat(balance()).isEqualTo("0/4");
        assertThat(decide(karim, approval, "approve", null)).isEqualTo(403);
        assertThat(decide(salma, approval, "approve", null)).isEqualTo(204);
        assertThat(balance()).isEqualTo("4/0");
        assertThat(decide(salma, approval, "reject", "trop tard")).isEqualTo(409);

        var notifications = send(yasmine, get("/api/v1/notifications"), null).body();
        assertThat(notifications.get(0).get("type").asText()).isEqualTo("REQUEST_APPROVED");
    }

    @Test
    void refusalNeedsAReasonAndFreesTheDays() throws Exception {
        submit(yasmine, "ANNUAL", "2027-08-18", "2027-08-24");
        String approval = approvalFor(karim);
        assertThat(decide(karim, approval, "reject", null)).isEqualTo(422);
        assertThat(balance()).isEqualTo("0/4");
        assertThat(decide(karim, approval, "reject", "Livraison prévue")).isEqualTo(204);
        assertThat(balance()).isEqualTo("0/0");
        // les dates redeviennent libres
        assertThat(submit(yasmine, "ANNUAL", "2027-08-18", "2027-08-24").status()).isEqualTo(201);
    }

    @Test
    void cancellingReturnsTheDays() throws Exception {
        String id = submit(yasmine, "ANNUAL", "2027-08-18", "2027-08-24").body().get("id").asText();
        String approval = approvalFor(karim);
        decide(karim, approval, "approve", null);
        decide(salma, approval, "approve", null);

        assertThat(send(karim, post("/api/v1/leave-requests/" + id + "/cancel"), null).status()).isEqualTo(404);
        assertThat(send(yasmine, post("/api/v1/leave-requests/" + id + "/cancel"), null).status()).isEqualTo(204);
        assertThat(balance()).isEqualTo("0/0");
        assertThat(send(yasmine, post("/api/v1/leave-requests/" + id + "/cancel"), null).status()).isEqualTo(409);
    }

    @Test
    void rejectsOverlapPastDatesAndOverdraft() throws Exception {
        assertThat(submit(yasmine, "ANNUAL", "2027-09-06", "2027-09-08").status()).isEqualTo(201);
        assertThat(submit(yasmine, "UNPAID", "2027-09-08", "2027-09-09").status()).isEqualTo(409);
        assertThat(submit(yasmine, "ANNUAL", "2027-05-03", "2027-05-04").status()).isEqualTo(422);
        assertThat(submit(yasmine, "ANNUAL", "2027-10-01", "2027-10-29").status()).isEqualTo(422);
        assertThat(balance()).isEqualTo("0/3");
        assertThat(jdbc.sql("SELECT count(*) FROM leave_requests").query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void unpaidLeaveDoesNotTouchTheBalance() throws Exception {
        assertThat(submit(yasmine, "UNPAID", "2027-09-06", "2027-09-08").status()).isEqualTo(201);
        assertThat(balance()).isEqualTo("0/0");
    }

    @Test
    void delegateMayDecideDuringTheDelegation() throws Exception {
        String id = submit(yasmine, "ANNUAL", "2027-08-18", "2027-08-24").body().get("id").asText();
        assertThat(send(salma, get("/api/v1/approvals"), null).body()).isEmpty();
        jdbc.sql("""
                INSERT INTO delegations (company_id, from_employee_id, to_employee_id, date_from, date_to)
                SELECT k.company_id, k.id, s.id, DATE '2027-05-25', DATE '2027-06-10'
                FROM employees k, employees s WHERE k.matricule = 'M002' AND s.matricule = 'M001'""").update();

        assertThat(send(salma, get("/api/v1/leave-requests/" + id), null).status()).isEqualTo(200);
        assertThat(decide(salma, approvalFor(salma), "approve", null)).isEqualTo(204);
    }

    @Test
    void refusesARequestNobodyCanApprove() throws Exception {
        // Salma n'a pas de manager
        assertThat(submit(salma, "ANNUAL", "2027-08-18", "2027-08-24").status()).isEqualTo(422);
        assertThat(jdbc.sql("SELECT sum(pending)::int FROM leave_balances").query(Integer.class).single()).isZero();
    }
}
