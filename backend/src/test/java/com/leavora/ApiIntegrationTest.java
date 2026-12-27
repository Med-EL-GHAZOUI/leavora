package com.leavora;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class ApiIntegrationTest {
    private static final EmbeddedPostgres POSTGRES = start();
    private static final String PASSWORD = UUID.randomUUID().toString();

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

    private String token(String email) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(login(email, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(body).get("accessToken").asText();
    }

    private static String login(String email, String password) {
        return "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password);
    }

    @Test
    void refusesWrongPasswordAndMissingToken() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(login("yasmine@demo.test", "faux"))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/leave-balances/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void reservesEmployeeListToHr() throws Exception {
        mvc.perform(get("/api/v1/employees").header("Authorization", token("yasmine@demo.test")))
                .andExpect(status().isForbidden());
    }

    @Test
    void hidesOtherCompanies() throws Exception {
        UUID other = jdbc.sql("INSERT INTO companies (name) VALUES ('Autre') RETURNING id").query(UUID.class).single();
        UUID department = jdbc.sql("INSERT INTO departments (company_id, name) VALUES (?, 'X') RETURNING id")
                .param(other).query(UUID.class).single();
        jdbc.sql("""
                INSERT INTO employees (company_id, department_id, matricule, first_name, last_name, hire_date)
                VALUES (?, ?, 'Z1', 'Autre', 'Personne', DATE '2025-01-01')""").params(other, department).update();

        mvc.perform(get("/api/v1/employees").header("Authorization", token("salma@demo.test")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void returnsBalanceAndPreview() throws Exception {
        String bearer = token("yasmine@demo.test");
        mvc.perform(get("/api/v1/leave-balances/me").header("Authorization", bearer))
                .andExpect(jsonPath("$[0].available").value(18.0));
        mvc.perform(post("/api/v1/leave-requests/preview").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startDate\":\"2027-08-18\",\"endDate\":\"2027-08-24\"}"))
                .andExpect(jsonPath("$.days").value(4));
    }

    @Test
    void databaseForbidsOverlapAndCrossCompanyLinks() {
        UUID company = one("SELECT id FROM companies WHERE name = 'Société Démo'");
        UUID employee = one("SELECT id FROM employees WHERE matricule = 'M003'");
        UUID type = one("SELECT id FROM leave_types WHERE code = 'ANNUAL'");
        UUID policy = jdbc.sql("""
                INSERT INTO leave_policies (company_id, leave_type_id, name, days_per_month, counting_mode, valid_from)
                VALUES (?, ?, 'Essai', 1.5, 'WORKING', DATE '2027-01-01') RETURNING id""")
                .params(company, type).query(UUID.class).single();
        request(company, employee, type, policy, "2027-09-06", "2027-09-08", false, true);
        // l'après-midi du dernier jour reste libre
        request(company, employee, type, policy, "2027-09-08", "2027-09-09", true, false);
        assertThatThrownBy(() -> request(company, employee, type, policy, "2027-09-09", "2027-09-10", false, false))
                .isInstanceOf(DataIntegrityViolationException.class);

        UUID stranger = jdbc.sql("INSERT INTO companies (name) VALUES ('Tierce') RETURNING id").query(UUID.class).single();
        assertThatThrownBy(() -> request(stranger, employee, type, policy, "2027-10-04", "2027-10-05", false, false))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.sql("SELECT count(*) FROM leave_requests").query(Long.class).single()).isEqualTo(2);
    }

    private UUID one(String sql) {
        return jdbc.sql(sql).query(UUID.class).single();
    }

    private void request(UUID company, UUID employee, UUID type, UUID policy, String from, String to,
                         boolean startHalf, boolean endHalf) {
        jdbc.sql("""
                INSERT INTO leave_requests (company_id, employee_id, leave_type_id, policy_id, start_date, end_date,
                                            start_half_day, end_half_day, days, status)
                VALUES (?, ?, ?, ?, ?::date, ?::date, ?, ?, 1, 'EN_ATTENTE')""")
                .params(company, employee, type, policy, from, to, startHalf, endHalf)
                .update();
    }
}
