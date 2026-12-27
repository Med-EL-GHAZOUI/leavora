package com.leavora;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.beans.factory.annotation.Autowired;

class AdministrationTest extends IntegrationTest {

    @Autowired PasswordEncoder passwords;

    private String superAdmin() throws Exception {
        UUID user = id("INSERT INTO users (email, password_hash) VALUES ('root@demo.test', ?) RETURNING id",
                passwords.encode(PASSWORD));
        jdbc.sql("INSERT INTO user_roles (user_id, role) VALUES (?, 'SUPER_ADMIN')").param(user).update();
        return token("root@demo.test");
    }

    /** De la création de l'entreprise à un congé approuvé, uniquement par l'API. */
    @Test
    void aNewCompanyCanBeSetUpEntirelyThroughTheApi() throws Exception {
        String root = superAdmin();
        Reply company = create(root, "/api/v1/platform/companies", "{'name':'Atlas','adminEmail':'admin@atlas.test'}");
        assertThat(company.status()).isEqualTo(201);
        String admin = join("admin@atlas.test");

        String department = create(admin, "/api/v1/departments", "{'name':'Ventes','minPresent':1}").text("id");
        String employee = "{'matricule':'%s','firstName':'%s','lastName':'Test','departmentId':'%s',"
                + "'managerId':%s,'hireDate':'2025-01-06','email':'%s','roles':['%s']}";
        String boss = create(admin, "/api/v1/employees", employee, "A1", "Nadia", department, "null",
                "nadia@atlas.test", "MANAGER").text("id");
        Reply member = create(admin, "/api/v1/employees", employee, "A2", "Omar", department, "\"" + boss + "\"",
                "omar@atlas.test", "EMPLOYEE");
        assertThat(member.status()).isEqualTo(201);

        Reply annual = create(admin, "/api/v1/leave-types",
                "{'code':'ANNUAL','name':'Congé annuel','deductsBalance':true}");
        String policy = create(admin, "/api/v1/leave-policies",
                "{'leaveTypeId':'%s','name':'Standard','daysPerMonth':1.5,'maxCarryOver':5,"
                        + "'countingMode':'WORKING','validFrom':'2027-01-01'}", annual.text("id")).text("id");
        assertThat(create(admin, "/api/v1/employees/" + member.text("id") + "/policy-assignments",
                "{'policyId':'%s','dateFrom':'2027-01-01'}", policy).status()).isEqualTo(201);
        assertThat(create(admin, "/api/v1/holidays", "{'date':'2027-08-20','label':'Fête'}").status()).isEqualTo(201);
        assertThat(create(admin, "/api/v1/workflows",
                "{'name':'Manager','steps':[{'approverKind':'DIRECT_MANAGER'}]}").status()).isEqualTo(201);

        assertThat(create(admin, "/api/v1/leave-balances/open", "{'year':2027}").status()).isEqualTo(200);
        assertThat(create(admin, "/api/v1/leave-balances/accrue", "{'year':2027,'month':5}").status()).isEqualTo(200);

        String omar = join("omar@atlas.test");
        assertThat(fetch(omar, "/api/v1/leave-balances/me").body().get(0).get("available").asDouble()).isEqualTo(7.5);
        Reply request = create(omar, "/api/v1/leave-requests",
                "{'leaveTypeId':'%s','startDate':'2027-08-18','endDate':'2027-08-24'}", annual.text("id"));
        assertThat(request.status()).isEqualTo(201);
        assertThat(request.body().get("days").asInt()).isEqualTo(4);
        String nadia = join("nadia@atlas.test");
        assertThat(create(nadia, "/api/v1/approvals/" + approvalFor(nadia) + "/approve", null).status()).isEqualTo(204);

        // l'entreprise suspendue ne se connecte plus
        assertThat(replace(root, "/api/v1/platform/companies/" + company.text("id") + "/status",
                "{'status':'SUSPENDED'}").status()).isEqualTo(204);
        assertThat(login("omar@atlas.test", PASSWORD).status()).isEqualTo(401);
    }

    @Test
    void anotherCompanyIsInvisible() throws Exception {
        create(superAdmin(), "/api/v1/platform/companies", "{'name':'Atlas','adminEmail':'admin@atlas.test'}");
        String outsider = join("admin@atlas.test");
        UUID yasmine = employee("M003");

        assertThat(fetch(outsider, "/api/v1/employees/" + yasmine).status()).isEqualTo(404);
        assertThat(fetch(outsider, "/api/v1/employees/" + yasmine + "/leave-balances").body()).isEmpty();
        assertThat(replace(outsider, "/api/v1/users/" + id("SELECT id FROM users WHERE email = 'yasmine@demo.test'")
                + "/active", "{'active':false}").status()).isEqualTo(404);
        assertThat(create(outsider, "/api/v1/leave-balances/adjustments",
                "{'employeeId':'%s','leaveTypeId':'%s','year':2027,'days':1,'reason':'x'}", yasmine, type("ANNUAL"))
                .status()).isEqualTo(422);
        assertThat(create(outsider, "/api/v1/employees/" + yasmine + "/policy-assignments",
                "{'policyId':'%s','dateFrom':'2028-01-01'}", id("SELECT id FROM leave_policies LIMIT 1"))
                .status()).isEqualTo(404);
    }

    @Test
    void hrCannotEscalateAndEmployeesCannotAdminister() throws Exception {
        String salma = token("salma@demo.test");
        String yasmine = token("yasmine@demo.test");

        assertThat(create(salma, "/api/v1/users/invitations",
                "{'email':'x@demo.test','roles':['COMPANY_ADMIN']}").status()).isEqualTo(403);
        assertThat(create(salma, "/api/v1/users/invitations",
                "{'email':'x@demo.test','roles':['SUPER_ADMIN']}").status()).isEqualTo(422);
        assertThat(create(salma, "/api/v1/platform/companies", "{'name':'Z','adminEmail':'z@z.test'}").status())
                .isEqualTo(403);
        for (String path : new String[] {"/api/v1/departments", "/api/v1/users", "/api/v1/leave-policies"}) {
            assertThat(fetch(yasmine, path).status()).as(path).isEqualTo(403);
        }
        assertThat(create(yasmine, "/api/v1/holidays", "{'date':'2027-12-01','label':'x'}").status()).isEqualTo(403);
    }

    @Test
    void theHierarchyStaysSoundAndReferenceDataIsProtected() throws Exception {
        String salma = token("salma@demo.test");
        UUID department = id("SELECT id FROM departments");
        // Salma ne peut pas avoir pour manager quelqu'un qu'elle encadre
        assertThat(replace(salma, "/api/v1/employees/" + employee("M001"),
                "{'matricule':'M001','firstName':'Salma','lastName':'Idrissi','departmentId':'%s',"
                        + "'managerId':'%s','hireDate':'2024-03-01'}", department, employee("M003")).status())
                .isEqualTo(422);
        assertThat(send(salma, delete("/api/v1/departments/" + department), null).status()).isEqualTo(409);
        assertThat(create(salma, "/api/v1/departments", "{'name':'Développement'}").status()).isEqualTo(409);
        assertThat(create(salma, "/api/v1/workflows",
                "{'name':'RH','steps':[{'approverKind':'HR','minDays':5}]}").status()).isEqualTo(422);
    }

    @Test
    void aNewWorkflowOnlyAppliesToNewRequests() throws Exception {
        String yasmine = token("yasmine@demo.test");
        String karim = token("karim@demo.test");
        String salma = token("salma@demo.test");
        submit(yasmine, "ANNUAL", "2027-08-18", "2027-08-24");
        assertThat(create(salma, "/api/v1/workflows", "{'name':'RH seul','steps':[{'approverKind':'HR'}]}")
                .body().get("version").asInt()).isEqualTo(2);
        submit(yasmine, "ANNUAL", "2027-09-06", "2027-09-08");

        assertThat(fetch(karim, "/api/v1/approvals").body()).hasSize(1);
        assertThat(fetch(salma, "/api/v1/approvals").body()).hasSize(1);
    }

    @Test
    void aNewPolicyVersionMovesTheAssignments() throws Exception {
        String salma = token("salma@demo.test");
        assertThat(create(salma, "/api/v1/leave-policies",
                "{'leaveTypeId':'%s','name':'Permanents','daysPerMonth':2,'maxCarryOver':0,"
                        + "'countingMode':'CALENDAR','validFrom':'2027-09-01'}", type("ANNUAL")).body()
                .get("version").asInt()).isEqualTo(2);

        String yasmine = token("yasmine@demo.test");
        assertThat(submit(yasmine, "ANNUAL", "2027-08-27", "2027-08-30").body().get("days").asInt()).isEqualTo(2);
        assertThat(submit(yasmine, "ANNUAL", "2027-09-03", "2027-09-06").body().get("days").asInt()).isEqualTo(4);
    }

    @Test
    void deactivationClosesTheAccount() throws Exception {
        String salma = token("salma@demo.test");
        String session = login("yasmine@demo.test", PASSWORD).text("refreshToken");
        assertThat(replace(salma, "/api/v1/employees/" + employee("M002") + "/active", "{'active':false}").status())
                .isEqualTo(409);
        assertThat(replace(salma, "/api/v1/employees/" + employee("M003") + "/active", "{'active':false}").status())
                .isEqualTo(204);
        assertThat(login("yasmine@demo.test", PASSWORD).status()).isEqualTo(401);
        assertThat(create(null, "/api/v1/auth/refresh", "{'refreshToken':'%s'}", session).status()).isEqualTo(401);
    }
}
