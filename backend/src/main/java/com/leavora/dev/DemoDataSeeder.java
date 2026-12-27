package com.leavora.dev;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Données fictives, uniquement avec le profil « dev ». */
@Component
@Profile("dev")
class DemoDataSeeder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final JdbcClient jdbc;
    private final PasswordEncoder passwords;
    private final String demoPassword;

    DemoDataSeeder(JdbcClient jdbc, PasswordEncoder passwords, @Value("${leavora.demo-password}") String demoPassword) {
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.demoPassword = demoPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (demoPassword.isBlank()) {
            log.warn("LEAVORA_DEMO_PASSWORD absent : aucune donnée de démonstration créée");
            return;
        }
        if (jdbc.sql("SELECT count(*) FROM companies").query(Long.class).single() > 0) {
            return;
        }
        UUID company = insert("INSERT INTO companies (name) VALUES ('Société Démo') RETURNING id");
        UUID department = insert("INSERT INTO departments (company_id, name, min_present) VALUES (?, 'Développement', 4) RETURNING id", company);
        UUID hr = user(company, "salma@demo.test", "HR", "EMPLOYEE");
        UUID manager = user(company, "karim@demo.test", "MANAGER", "EMPLOYEE");
        UUID employee = user(company, "yasmine@demo.test", "EMPLOYEE");
        UUID salma = employee(company, hr, department, null, "M001", "Salma", "Idrissi", "Responsable RH");
        UUID karim = employee(company, manager, department, salma, "M002", "Karim", "Alaoui", "Chef d'équipe");
        UUID yasmine = employee(company, employee, department, karim, "M003", "Yasmine", "Benali", "Développeuse");
        UUID annual = insert("INSERT INTO leave_types (company_id, code, name) VALUES (?, 'ANNUAL', 'Congé annuel') RETURNING id", company);
        UUID unpaid = insert("INSERT INTO leave_types (company_id, code, name, deducts_balance) VALUES (?, 'UNPAID', 'Congé sans solde', false) RETURNING id", company);
        for (UUID type : new UUID[] {annual, unpaid}) {
            UUID policy = insert("""
                    INSERT INTO leave_policies (company_id, leave_type_id, name, days_per_month, counting_mode, valid_from)
                    VALUES (?, ?, 'Permanents', 1.5, 'WORKING', DATE '2026-01-01') RETURNING id""", company, type);
            for (UUID person : new UUID[] {salma, karim, yasmine}) {
                jdbc.sql("INSERT INTO leave_policy_assignments (company_id, employee_id, policy_id, date_from) VALUES (?, ?, ?, DATE '2026-01-01')")
                        .params(company, person, policy)
                        .update();
            }
        }
        for (UUID person : new UUID[] {salma, karim, yasmine}) {
            jdbc.sql("INSERT INTO leave_balances (company_id, employee_id, leave_type_id, year, acquired, accrued_month, carry_over_done) VALUES (?, ?, ?, 2027, 18, 12, true)")
                    .params(company, person, annual)
                    .update();
        }
        UUID circuit = insert("INSERT INTO approval_workflows (company_id, name) VALUES (?, 'Manager puis RH') RETURNING id", company);
        jdbc.sql("INSERT INTO workflow_steps (company_id, workflow_id, position, approver_kind, delegable) VALUES (?, ?, 1, 'DIRECT_MANAGER', true)")
                .params(company, circuit)
                .update();
        jdbc.sql("INSERT INTO workflow_steps (company_id, workflow_id, position, approver_kind) VALUES (?, ?, 2, 'HR')")
                .params(company, circuit)
                .update();
        // Fêtes à date fixe ; les fêtes religieuses sont saisies par les RH chaque année
        for (String day : new String[] {"01-01", "01-11", "01-14", "05-01", "07-30", "08-14", "08-20", "08-21", "10-31", "11-06", "11-18"}) {
            jdbc.sql("INSERT INTO holidays (company_id, date, label) VALUES (?, ?::date, 'Fête nationale')")
                    .params(company, "2027-" + day)
                    .update();
        }
    }

    private UUID insert(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query(UUID.class).single();
    }

    private UUID user(UUID company, String email, String... roles) {
        UUID id = insert("INSERT INTO users (company_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                company, email, passwords.encode(demoPassword));
        for (String role : roles) {
            jdbc.sql("INSERT INTO user_roles (user_id, role) VALUES (?, ?)").params(id, role).update();
        }
        return id;
    }

    private UUID employee(UUID company, UUID user, UUID department, UUID manager, String matricule,
                          String firstName, String lastName, String position) {
        return insert("""
                INSERT INTO employees (company_id, user_id, department_id, manager_id, matricule, first_name, last_name, position, hire_date)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, DATE '2024-03-01') RETURNING id""",
                company, user, department, manager, matricule, firstName, lastName, position);
    }
}
