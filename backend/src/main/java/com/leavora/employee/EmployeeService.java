package com.leavora.employee;

import com.leavora.common.Api;
import com.leavora.notification.Journal;
import com.leavora.organization.UserService;
import com.leavora.security.Accounts;
import com.leavora.security.Tenant;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class EmployeeService {
    private final JdbcClient jdbc;
    private final Accounts accounts;
    private final UserService users;
    private final Journal journal;

    EmployeeService(JdbcClient jdbc, Accounts accounts, UserService users, Journal journal) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.users = users;
        this.journal = journal;
    }

    record Fields(String matricule, String firstName, String lastName, String phone, String position,
                  UUID departmentId, UUID managerId, LocalDate hireDate) {
    }

    /** Avec une adresse e-mail, le compte est créé et invité dans la même transaction. */
    UUID create(Jwt jwt, Fields fields, String email, Set<String> roles) {
        UUID company = Tenant.companyId(jwt);
        lockHierarchy(company);
        checkDepartment(company, fields.departmentId());
        UUID user = null;
        if (email != null) {
            Set<String> granted = roles == null || roles.isEmpty() ? Set.of("EMPLOYEE") : roles;
            users.checkGrant(jwt, granted);
            user = accounts.invite(company, email, granted);
        }
        UUID id = jdbc.sql("""
                        INSERT INTO employees (company_id, user_id, department_id, manager_id, matricule, first_name,
                                               last_name, phone, position, hire_date)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
                .params(company, user, fields.departmentId(), fields.managerId(), fields.matricule().strip(),
                        fields.firstName().strip(), fields.lastName().strip(), fields.phone(), fields.position(),
                        fields.hireDate())
                .query(UUID.class)
                .single();
        journal.audit(company, Tenant.userId(jwt), "CREATED", "employee", id);
        return id;
    }

    void update(Jwt jwt, UUID id, Fields fields) {
        UUID company = Tenant.companyId(jwt);
        lockHierarchy(company);
        checkDepartment(company, fields.departmentId());
        checkManager(company, id, fields.managerId());
        int rows = jdbc.sql("""
                        UPDATE employees SET department_id = ?, manager_id = ?, matricule = ?, first_name = ?,
                                             last_name = ?, phone = ?, position = ?, hire_date = ?
                        WHERE id = ? AND company_id = ?""")
                .params(fields.departmentId(), fields.managerId(), fields.matricule().strip(), fields.firstName().strip(),
                        fields.lastName().strip(), fields.phone(), fields.position(), fields.hireDate(), id, company)
                .update();
        if (rows == 0) {
            throw Api.notFound();
        }
        journal.audit(company, Tenant.userId(jwt), "UPDATED", "employee", id);
    }

    /** La fiche et le compte suivent le même état. */
    void setActive(Jwt jwt, UUID id, boolean active) {
        UUID company = Tenant.companyId(jwt);
        lockHierarchy(company);
        record Current(UUID userId) {
        }
        Current current = jdbc.sql("SELECT user_id FROM employees WHERE id = ? AND company_id = ?")
                .params(id, company).query(Current.class).optional().orElseThrow(Api::notFound);
        if (!active) {
            boolean leads = jdbc.sql("SELECT EXISTS (SELECT 1 FROM employees WHERE manager_id = ? AND status = 'ACTIVE')")
                    .param(id).query(Boolean.class).single();
            if (leads) {
                throw Api.conflict("Rattachez d'abord son équipe à un autre manager");
            }
        }
        if (current.userId() != null) {
            users.checkManage(jwt, company, current.userId());
            jdbc.sql("UPDATE users SET active = ? WHERE id = ?").params(active, current.userId()).update();
            if (!active) {
                accounts.endSessions(current.userId());
            }
        }
        jdbc.sql("UPDATE employees SET status = ? WHERE id = ?").params(active ? "ACTIVE" : "INACTIVE", id).update();
        journal.audit(company, Tenant.userId(jwt), active ? "ACTIVATED" : "DEACTIVATED", "employee", id);
    }

    /** Une modification de la hiérarchie à la fois par entreprise, sinon deux requêtes créent une boucle. */
    private void lockHierarchy(UUID company) {
        jdbc.sql("SELECT id FROM companies WHERE id = ? FOR NO KEY UPDATE").param(company).query(UUID.class).single();
    }

    private void checkDepartment(UUID company, UUID department) {
        boolean ok = jdbc.sql("SELECT EXISTS (SELECT 1 FROM departments WHERE id = ? AND company_id = ? AND active)")
                .params(department, company).query(Boolean.class).single();
        if (!ok) {
            throw Api.unprocessable("Département inconnu ou désactivé");
        }
    }

    private void checkManager(UUID company, UUID employee, UUID manager) {
        if (manager == null) {
            return;
        }
        boolean loop = jdbc.sql("""
                        WITH RECURSIVE chain AS (
                          SELECT id, manager_id FROM employees WHERE id = ? AND company_id = ?
                          UNION
                          SELECT e.id, e.manager_id FROM employees e JOIN chain c ON e.id = c.manager_id
                        ) SELECT EXISTS (SELECT 1 FROM chain WHERE id = ?)""")
                .params(manager, company, employee)
                .query(Boolean.class)
                .single();
        if (loop) {
            throw Api.unprocessable("La hiérarchie ferait une boucle");
        }
    }
}
