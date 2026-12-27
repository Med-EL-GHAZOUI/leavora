package com.leavora.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.UUID;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class ReportsAndNotificationsTest {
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
        registry.add("leavora.notifications.delay", () -> "1h");
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired ObjectMapper json;
    @Autowired Dispatcher dispatcher;
    @MockitoBean EmailGateway email;
    @MockitoBean PushGateway push;

    private String token(String user) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s@demo.test\",\"password\":\"%s\"}".formatted(user, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(body).get("accessToken").asText();
    }

    private long count(String sql) {
        return jdbc.sql(sql).query(Long.class).single();
    }

    @Test
    void notifiesReportsAndShowsTheCalendar() throws Exception {
        String karim = token("karim");
        String yasmine = token("yasmine");
        String salma = token("salma");
        for (String device : new String[] {"telephone-actif", "telephone-perdu"}) {
            mvc.perform(post("/api/v1/devices").header("Authorization", karim)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + device + "\"}"))
                    .andExpect(status().isNoContent());
        }
        String type = jdbc.sql("SELECT id::text FROM leave_types WHERE code = 'ANNUAL'").query(String.class).single();
        mvc.perform(post("/api/v1/leave-requests").header("Authorization", yasmine)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"leaveTypeId\":\"%s\",\"startDate\":\"2027-03-01\",\"endDate\":\"2027-03-03\"}"
                                .formatted(type)))
                .andExpect(status().isCreated());

        // un envoi en échec reste à faire, sans nouvel essai immédiat
        reset(email, push);
        when(email.enabled()).thenReturn(true);
        doThrow(new IllegalStateException("SMTP en panne")).when(email).send(any(), any());
        dispatcher.dispatch();
        dispatcher.dispatch();
        verify(email, times(1)).send(eq("karim@demo.test"), any());
        assertThat(count("SELECT count(*) FROM notifications WHERE email_sent_at IS NOT NULL")).isZero();

        reset(email);
        when(email.enabled()).thenReturn(true);
        when(push.enabled()).thenReturn(true);
        when(push.send(eq("telephone-actif"), any())).thenReturn(true);
        jdbc.sql("UPDATE notifications SET email_next_at = now()").update();
        dispatcher.dispatch();
        dispatcher.dispatch();
        verify(email, times(1)).send(eq("karim@demo.test"), argThat(m -> m.body().contains("Yasmine Benali")));
        verify(push, times(1)).send(eq("telephone-actif"), any());
        assertThat(count("SELECT count(*) FROM device_tokens")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM notifications WHERE email_sent_at IS NULL OR push_sent_at IS NULL"))
                .isZero();

        String period = "?from=2027-03-01&to=2027-03-31";
        mvc.perform(get("/api/v1/calendar" + period).header("Authorization", karim))
                .andExpect(jsonPath("$.absences[0].status").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.absences[0].type").value("Congé annuel"));
        // approuvé : visible des RH, puis d'un simple collègue de département, sans le type
        jdbc.sql("UPDATE leave_requests SET status = 'APPROUVEE'").update();
        mvc.perform(get("/api/v1/calendar" + period).header("Authorization", salma))
                .andExpect(jsonPath("$.absences.length()").value(1));
        jdbc.sql("""
                UPDATE employees SET manager_id = NULL WHERE matricule = 'M003'""").update();
        mvc.perform(get("/api/v1/calendar" + period).header("Authorization", karim))
                .andExpect(jsonPath("$.absences[0].employee").value("Yasmine Benali"))
                .andExpect(jsonPath("$.absences[0].type").isEmpty());

        mvc.perform(get("/api/v1/reports/leaves.xlsx" + period).header("Authorization", yasmine))
                .andExpect(status().isForbidden());
        byte[] excel = mvc.perform(get("/api/v1/reports/leaves.xlsx" + period).header("Authorization", salma))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(excel))) {
            assertThat(workbook.getSheetAt(0).getRow(1).getCell(1).getStringCellValue()).isEqualTo("Benali Yasmine");
        }
        byte[] pdf = mvc.perform(get("/api/v1/reports/leaves.pdf" + period).header("Authorization", salma))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
        mvc.perform(get("/api/v1/reports/leaves.pdf?from=2027-01-01&to=2029-01-01").header("Authorization", salma))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
