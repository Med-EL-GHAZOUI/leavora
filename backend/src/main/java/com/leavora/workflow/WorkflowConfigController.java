package com.leavora.workflow;

import com.leavora.common.Api;
import com.leavora.notification.Journal;
import com.leavora.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Un circuit n'est jamais modifié : chaque enregistrement crée une version,
 * et les demandes en cours terminent sur celle avec laquelle elles ont commencé.
 */
@RestController
@RequestMapping("/api/v1/workflows")
@PreAuthorize("hasAnyRole('HR', 'COMPANY_ADMIN')")
@Transactional
class WorkflowConfigController {
    private final JdbcClient jdbc;
    private final Journal journal;

    WorkflowConfigController(JdbcClient jdbc, Journal journal) {
        this.jdbc = jdbc;
        this.journal = journal;
    }

    record StepRequest(@NotNull @Pattern(regexp = "DIRECT_MANAGER|UPPER_MANAGER|HR|USER") String approverKind,
                       UUID approverUserId, boolean delegable, @Min(1) Integer slaDays,
                       @DecimalMin("0") BigDecimal minDays, Boolean refusalCommentRequired) {
    }

    record WorkflowRequest(@NotBlank @Size(max = 120) String name,
                           @NotEmpty @Size(max = 10) List<@Valid @NotNull StepRequest> steps) {
    }

    record Step(int position, String approverKind, UUID approverUserId, boolean delegable, Integer slaDays,
                BigDecimal minDays, boolean refusalCommentRequired) {
    }

    record Workflow(UUID id, String name, int version, List<Step> steps) {
    }

    private record Header(UUID id, String name, int version) {
    }

    @GetMapping("/active")
    Workflow active(@AuthenticationPrincipal Jwt jwt) {
        Header header = jdbc.sql("""
                        SELECT id, name, version FROM approval_workflows
                        WHERE company_id = ? AND active ORDER BY version DESC LIMIT 1""")
                .param(Tenant.companyId(jwt))
                .query(Header.class)
                .optional()
                .orElseThrow(Api::notFound);
        List<Step> steps = jdbc.sql("""
                        SELECT position, approver_kind, approver_user_id, delegable, sla_days, min_days,
                               refusal_comment_required
                        FROM workflow_steps WHERE workflow_id = ? ORDER BY position""")
                .param(header.id())
                .query(Step.class)
                .list();
        return new Workflow(header.id(), header.name(), header.version(), steps);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Workflow save(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody WorkflowRequest body) {
        UUID company = Tenant.companyId(jwt);
        // sans étape valable pour toute durée, une courte demande serait sans validateur
        if (body.steps().stream().noneMatch(s -> s.minDays() == null || s.minDays().signum() == 0)) {
            throw Api.unprocessable("Au moins une étape doit s'appliquer à toutes les demandes (minDays = 0)");
        }
        for (StepRequest step : body.steps()) {
            checkApprover(company, step);
        }
        jdbc.sql("SELECT id FROM companies WHERE id = ? FOR NO KEY UPDATE").param(company).query(UUID.class).single();
        jdbc.sql("UPDATE approval_workflows SET active = false WHERE company_id = ? AND active").param(company).update();
        UUID id = jdbc.sql("""
                        INSERT INTO approval_workflows (company_id, name, version)
                        SELECT ?, ?, coalesce(max(version), 0) + 1 FROM approval_workflows WHERE company_id = ?
                        RETURNING id""")
                .params(company, body.name().strip(), company)
                .query(UUID.class)
                .single();
        int position = 0;
        for (StepRequest step : body.steps()) {
            jdbc.sql("""
                            INSERT INTO workflow_steps (company_id, workflow_id, position, approver_kind, approver_user_id,
                                                        delegable, sla_days, min_days, refusal_comment_required)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                    .params(company, id, ++position, step.approverKind(), step.approverUserId(), step.delegable(),
                            step.slaDays(), step.minDays() == null ? BigDecimal.ZERO : step.minDays(),
                            step.refusalCommentRequired() == null || step.refusalCommentRequired())
                    .update();
        }
        journal.audit(company, Tenant.userId(jwt), "PUBLISHED", "workflow", id);
        return active(jwt);
    }

    private void checkApprover(UUID company, StepRequest step) {
        if (!step.approverKind().equals("USER")) {
            if (step.approverUserId() != null) {
                throw Api.unprocessable("approverUserId n'est utilisé que pour une étape USER");
            }
            return;
        }
        boolean valid = jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM users u JOIN employees e ON e.user_id = u.id
                        WHERE u.id = ? AND u.company_id = ? AND u.active)""")
                .params(step.approverUserId(), company)
                .query(Boolean.class)
                .single();
        if (!valid) {
            throw Api.unprocessable("Le validateur désigné doit être un employé actif avec un compte");
        }
    }
}
