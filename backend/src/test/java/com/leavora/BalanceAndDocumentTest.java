package com.leavora;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class BalanceAndDocumentTest extends IntegrationTest {

    private String annual(String column, int year) {
        return jdbc.sql("SELECT " + column + " FROM leave_balances b JOIN employees e ON e.id = b.employee_id "
                        + "WHERE e.matricule = 'M003' AND b.year = ?")
                .param(year).query(String.class).single();
    }

    @Test
    void accrualAndCarryOverCanBeReplayed() throws Exception {
        String salma = token("salma@demo.test");
        jdbc.sql("UPDATE leave_policies SET max_carry_over = 5").update();
        clock.now = Instant.parse("2028-03-02T09:00:00Z");
        salma = token("salma@demo.test");

        for (int i = 0; i < 2; i++) {
            assertThat(create(salma, "/api/v1/leave-balances/carry-over", "{'year':2027}").status()).isEqualTo(200);
            assertThat(create(salma, "/api/v1/leave-balances/accrue", "{'year':2028,'month':2}").status()).isEqualTo(200);
        }
        assertThat(annual("carried_over", 2028)).isEqualTo("5.00");
        assertThat(annual("acquired", 2028)).isEqualTo("3.00");
        assertThat(create(salma, "/api/v1/leave-balances/accrue", "{'year':2028,'month':3}").status()).isEqualTo(422);
        assertThat(create(salma, "/api/v1/leave-balances/carry-over", "{'year':2028}").status()).isEqualTo(422);
    }

    @Test
    void aLateHireOnlyAccruesFromTheHiringMonth() throws Exception {
        String salma = token("salma@demo.test");
        jdbc.sql("UPDATE employees SET hire_date = DATE '2027-03-16' WHERE matricule = 'M003'").update();
        jdbc.sql("UPDATE leave_balances SET acquired = 0, accrued_month = 0").update();

        create(salma, "/api/v1/leave-balances/accrue", "{'year':2027,'month':5}");

        // entrée le 16 mars : avril et mai seulement
        assertThat(annual("acquired", 2027)).isEqualTo("3.00");
    }

    @Test
    void manualAdjustmentIsTracedAndBounded() throws Exception {
        String salma = token("salma@demo.test");
        String body = "{'employeeId':'%s','leaveTypeId':'%s','year':2027,'days':%s,'reason':'Régularisation'}";
        Reply adjusted = create(salma, "/api/v1/leave-balances/adjustments", body, employee("M003"), type("ANNUAL"), "-3");
        assertThat(adjusted.status()).isEqualTo(200);
        assertThat(adjusted.body().get("available").asDouble()).isEqualTo(15);
        assertThat(fetch(salma, "/api/v1/leave-balances/" + adjusted.text("id") + "/transactions")
                .body().get(0).get("reason").asText()).isEqualTo("Régularisation");

        assertThat(create(salma, "/api/v1/leave-balances/adjustments", body, employee("M003"), type("ANNUAL"), "-16")
                .status()).isEqualTo(422);
        assertThat(create(salma, "/api/v1/leave-balances/adjustments", body, employee("M001"), type("ANNUAL"), "3")
                .status()).isEqualTo(403);
    }

    private Reply upload(String bearer, byte[] content) throws Exception {
        return send(bearer, multipart("/api/v1/attachments")
                .file(new MockMultipartFile("file", "../../certificat.pdf", "application/pdf", content)), null);
    }

    @Test
    void aMedicalCertificateIsRequiredAndProtected() throws Exception {
        String yasmine = token("yasmine@demo.test");
        String karim = token("karim@demo.test");
        String salma = token("salma@demo.test");
        jdbc.sql("UPDATE leave_types SET requires_attachment = true WHERE code = 'UNPAID'").update();
        String body = "{'leaveTypeId':'%s','startDate':'%s','endDate':'%s','attachmentIds':['%s']}";

        assertThat(submit(yasmine, "UNPAID", "2027-09-06", "2027-09-07").status()).isEqualTo(422);
        assertThat(upload(yasmine, "<html>pas un pdf</html>".getBytes()).status()).isEqualTo(422);
        Reply file = upload(yasmine, "%PDF-1.7 certificat".getBytes());
        assertThat(file.status()).isEqualTo(201);
        assertThat(file.text("fileName")).isEqualTo("certificat.pdf");

        // le fichier d'autrui ne peut pas être rattaché à sa propre demande
        assertThat(create(karim, "/api/v1/leave-requests", body, type("UNPAID"), "2027-09-06", "2027-09-07",
                file.text("id")).status()).isEqualTo(422);
        Reply request = create(yasmine, "/api/v1/leave-requests", body, type("UNPAID"), "2027-09-06", "2027-09-07",
                file.text("id"));
        assertThat(request.status()).isEqualTo(201);
        assertThat(create(yasmine, "/api/v1/leave-requests", body, type("UNPAID"), "2027-10-04", "2027-10-05",
                file.text("id")).status()).isEqualTo(422);

        String download = "/api/v1/attachments/" + file.text("id");
        assertThat(fetch(yasmine, download).status()).isEqualTo(200);
        assertThat(fetch(salma, download).status()).isEqualTo(200);
        assertThat(fetch(karim, download).status()).isEqualTo(404);
        assertThat(fetch(salma, "/api/v1/leave-requests/" + request.text("id") + "/attachments").body()).hasSize(1);
    }
}
