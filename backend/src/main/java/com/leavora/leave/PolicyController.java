package com.leavora.leave;

import com.leavora.common.Api;
import com.leavora.notification.Journal;
import com.leavora.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Une politique n'est jamais modifiée : reprendre le même nom crée la version suivante. */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('HR', 'COMPANY_ADMIN')")
@Transactional
class PolicyController {
    private final JdbcClient jdbc;
    private final Journal journal;

    PolicyController(JdbcClient jdbc, Journal journal) {
        this.jdbc = jdbc;
        this.journal = journal;
    }

    record PolicyRequest(@NotNull UUID leaveTypeId, @NotBlank @Size(max = 120) String name,
                         @NotNull @DecimalMin("0") @DecimalMax("31") @Digits(integer = 2, fraction = 2) BigDecimal daysPerMonth,
                         @NotNull @DecimalMin("0") @Digits(integer = 3, fraction = 2) BigDecimal maxCarryOver,
                         @NotNull WorkingDayCalculator.CountingMode countingMode, @NotNull LocalDate validFrom) {
    }

    record Policy(UUID id, UUID leaveTypeId, String name, int version, BigDecimal daysPerMonth,
                  BigDecimal maxCarryOver, String countingMode, LocalDate validFrom) {
    }

    record AssignmentRequest(@NotNull UUID policyId, @NotNull LocalDate dateFrom, LocalDate dateTo) {
    }

    record Assignment(UUID id, UUID policyId, String policy, int version, UUID leaveTypeId, LocalDate dateFrom,
                      LocalDate dateTo) {
    }

    private record Previous(int version, LocalDate validFrom) {
    }

    private static final String POLICY = """
            SELECT id, leave_type_id, name, version, days_per_month, max_carry_over, counting_mode, valid_from
            FROM leave_policies
            """;

    @GetMapping("/leave-policies")
    List<Policy> list(@AuthenticationPrincipal Jwt jwt) {
        return jdbc.sql(POLICY + "WHERE company_id = ? ORDER BY name, version DESC")
                .param(Tenant.companyId(jwt))
                .query(Policy.class)
                .list();
    }

    /** Les employés affectés à la version précédente passent à la nouvelle à sa date d'effet. */
    @PostMapping("/leave-policies")
    @ResponseStatus(HttpStatus.CREATED)
    Policy create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PolicyRequest body) {
        UUID company = Tenant.companyId(jwt);
        lock(company);
        jdbc.sql("SELECT id FROM leave_types WHERE id = ? AND company_id = ?")
                .params(body.leaveTypeId(), company).query(UUID.class).optional()
                .orElseThrow(() -> Api.unprocessable("Type de congé inconnu"));
        String name = body.name().strip();
        var previous = jdbc.sql("""
                        SELECT version, valid_from FROM leave_policies
                        WHERE company_id = ? AND leave_type_id = ? AND name = ? ORDER BY version DESC LIMIT 1""")
                .params(company, body.leaveTypeId(), name)
                .query(Previous.class)
                .optional();
        if (previous.isPresent() && !body.validFrom().isAfter(previous.get().validFrom())) {
            throw Api.unprocessable("La nouvelle version doit prendre effet après le " + previous.get().validFrom());
        }
        UUID id = jdbc.sql("""
                        INSERT INTO leave_policies (company_id, leave_type_id, name, version, days_per_month,
                                                    max_carry_over, counting_mode, valid_from)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
                .params(company, body.leaveTypeId(), name, previous.map(p -> p.version() + 1).orElse(1),
                        body.daysPerMonth(), body.maxCarryOver(), body.countingMode().name(), body.validFrom())
                .query(UUID.class)
                .single();
        previous.ifPresent(p -> moveAssignments(company, body.leaveTypeId(), name, id, body.validFrom()));
        journal.audit(company, Tenant.userId(jwt), "CREATED", "leave_policy", id);
        return jdbc.sql(POLICY + "WHERE id = ?").param(id).query(Policy.class).single();
    }

    @GetMapping("/employees/{employee}/policy-assignments")
    List<Assignment> assignments(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID employee) {
        return jdbc.sql("""
                        SELECT a.id, p.id AS policy_id, p.name AS policy, p.version, p.leave_type_id, a.date_from, a.date_to
                        FROM leave_policy_assignments a JOIN leave_policies p ON p.id = a.policy_id
                        WHERE a.company_id = ? AND a.employee_id = ? ORDER BY a.date_from DESC""")
                .params(Tenant.companyId(jwt), employee)
                .query(Assignment.class)
                .list();
    }

    /** Une seule politique par type et par jour : l'affectation en cours se termine la veille. */
    @PostMapping("/employees/{employee}/policy-assignments")
    @ResponseStatus(HttpStatus.CREATED)
    List<Assignment> assign(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID employee,
                            @Valid @RequestBody AssignmentRequest body) {
        UUID company = Tenant.companyId(jwt);
        if (body.dateTo() != null && body.dateTo().isBefore(body.dateFrom())) {
            throw Api.unprocessable("La date de fin précède la date de début");
        }
        lock(company);
        jdbc.sql("SELECT id FROM employees WHERE id = ? AND company_id = ?")
                .params(employee, company).query(UUID.class).optional().orElseThrow(Api::notFound);
        UUID type = jdbc.sql("SELECT leave_type_id FROM leave_policies WHERE id = ? AND company_id = ?")
                .params(body.policyId(), company).query(UUID.class).optional()
                .orElseThrow(() -> Api.unprocessable("Politique inconnue"));
        jdbc.sql("""
                UPDATE leave_policy_assignments a SET date_to = CAST(:from AS date) - 1
                FROM leave_policies p
                WHERE p.id = a.policy_id AND a.employee_id = :employee AND p.leave_type_id = :type
                  AND a.date_from < :from AND (a.date_to IS NULL OR a.date_to >= :from)""")
                .param("from", body.dateFrom())
                .param("employee", employee)
                .param("type", type)
                .update();
        boolean overlaps = jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM leave_policy_assignments a JOIN leave_policies p ON p.id = a.policy_id
                        WHERE a.employee_id = :employee AND p.leave_type_id = :type
                          AND (CAST(:to AS date) IS NULL OR a.date_from <= :to)
                          AND (a.date_to IS NULL OR a.date_to >= :from))""")
                .param("employee", employee)
                .param("type", type)
                .param("from", body.dateFrom())
                .param("to", body.dateTo(), java.sql.Types.DATE)
                .query(Boolean.class)
                .single();
        if (overlaps) {
            throw Api.conflict("Une autre affectation couvre déjà cette période");
        }
        UUID id = jdbc.sql("""
                        INSERT INTO leave_policy_assignments (company_id, employee_id, policy_id, date_from, date_to)
                        VALUES (?, ?, ?, ?, ?) RETURNING id""")
                .params(company, employee, body.policyId(), body.dateFrom(), body.dateTo())
                .query(UUID.class)
                .single();
        journal.audit(company, Tenant.userId(jwt), "CREATED", "policy_assignment", id);
        return assignments(jwt, employee);
    }

    private void moveAssignments(UUID company, UUID type, String name, UUID policy, LocalDate from) {
        String older = """
                IN (SELECT id FROM leave_policies WHERE company_id = :company AND leave_type_id = :type
                    AND name = :name AND id <> :policy)
                """;
        // les affectations à cheval sur la date d'effet sont prolongées par la nouvelle version
        jdbc.sql("""
                INSERT INTO leave_policy_assignments (company_id, employee_id, policy_id, date_from, date_to)
                SELECT company_id, employee_id, :policy, :from, date_to FROM leave_policy_assignments
                WHERE date_from < :from AND (date_to IS NULL OR date_to >= :from) AND policy_id """ + " " + older)
                .param("company", company).param("type", type).param("name", name)
                .param("policy", policy).param("from", from)
                .update();
        jdbc.sql("""
                UPDATE leave_policy_assignments SET date_to = CAST(:from AS date) - 1
                WHERE date_from < :from AND (date_to IS NULL OR date_to >= :from) AND policy_id """ + " " + older)
                .param("company", company).param("type", type).param("name", name)
                .param("policy", policy).param("from", from)
                .update();
        jdbc.sql("UPDATE leave_policy_assignments SET policy_id = :policy WHERE date_from >= :from AND policy_id " + older)
                .param("company", company).param("type", type).param("name", name)
                .param("policy", policy).param("from", from)
                .update();
    }

    private void lock(UUID company) {
        jdbc.sql("SELECT id FROM companies WHERE id = ? FOR NO KEY UPDATE").param(company).query(UUID.class).single();
    }
}
