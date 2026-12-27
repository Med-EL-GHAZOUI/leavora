package com.leavora.workflow;

import com.leavora.leave.BalanceService;
import com.leavora.notification.Journal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class WorkflowEngine {
    private final JdbcClient jdbc;
    private final Approvers approvers;
    private final BalanceService balances;
    private final Journal journal;

    WorkflowEngine(JdbcClient jdbc, Approvers approvers, BalanceService balances, Journal journal) {
        this.jdbc = jdbc;
        this.approvers = approvers;
        this.balances = balances;
        this.journal = journal;
    }

    public enum Decision { APPROVED, REJECTED }

    public record PendingApproval(UUID approvalId, UUID requestId, String employee, String type, LocalDate startDate,
                                  LocalDate endDate, BigDecimal days, String reason, int step) {
    }

    private record Instance(UUID id, UUID workflowId, int currentStep, String status) {
    }

    private record Request(UUID id, UUID employeeId, UUID userId, UUID leaveTypeId, LocalDate startDate,
                           BigDecimal days, boolean deductsBalance) {
    }

    private record Waiting(UUID approvalId, UUID requestId, UUID workflowId, UUID employeeId, String employee,
                           String type, LocalDate startDate, LocalDate endDate, BigDecimal days, String reason,
                           int step) {
    }

    /** Démarre le circuit actif de l'entreprise ; échoue si aucune étape n'a de validateur. */
    public void start(UUID company, UUID requestId, UUID employee, BigDecimal days) {
        UUID workflow = jdbc.sql("""
                        SELECT id FROM approval_workflows WHERE company_id = ? AND active
                        ORDER BY version DESC, name LIMIT 1""")
                .param(company)
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> unprocessable("Aucun circuit de validation actif"));
        var step = approvers.nextStep(workflow, 0, days)
                .orElseThrow(() -> unprocessable("Le circuit ne prévoit aucune étape pour cette durée"));
        // toutes les étapes doivent pouvoir être décidées, sinon la demande resterait bloquée
        for (var next = step; next != null; next = approvers.nextStep(workflow, next.position(), days).orElse(null)) {
            if (approvers.usersFor(next, company, employee).isEmpty()) {
                throw unprocessable("Aucun validateur pour l'étape " + next.position());
            }
        }
        jdbc.sql("""
                        INSERT INTO approval_instances (company_id, request_id, workflow_id, current_step, status)
                        VALUES (?, ?, ?, ?, 'IN_PROGRESS')""")
                .params(company, requestId, workflow, step.position())
                .update();
        journal.notify(company, approvers.usersFor(step, company, employee), "APPROVAL_REQUIRED", requestId);
    }

    public void cancel(UUID requestId) {
        jdbc.sql("UPDATE approval_instances SET status = 'CANCELLED' WHERE request_id = ? AND status = 'IN_PROGRESS'")
                .param(requestId)
                .update();
    }

    public boolean canDecide(UUID company, UUID user, UUID requestId) {
        return pendingFor(company, user).stream().anyMatch(p -> p.requestId().equals(requestId));
    }

    @Transactional(readOnly = true)
    public List<PendingApproval> pendingFor(UUID company, UUID user) {
        return jdbc.sql("""
                        SELECT i.id AS approval_id, r.id AS request_id, i.workflow_id, r.employee_id,
                               e.first_name || ' ' || e.last_name AS employee, t.name AS type,
                               r.start_date, r.end_date, r.days, r.reason, i.current_step AS step
                        FROM approval_instances i
                        JOIN leave_requests r ON r.id = i.request_id
                        JOIN employees e ON e.id = r.employee_id
                        JOIN leave_types t ON t.id = r.leave_type_id
                        WHERE i.company_id = ? AND i.status = 'IN_PROGRESS'
                        ORDER BY r.created_at""")
                .param(company)
                .query(Waiting.class)
                .list()
                .stream()
                .filter(w -> approvers.usersFor(approvers.step(w.workflowId(), w.step()), company, w.employeeId())
                        .contains(user))
                .map(w -> new PendingApproval(w.approvalId(), w.requestId(), w.employee(), w.type(), w.startDate(),
                        w.endDate(), w.days(), w.reason(), w.step()))
                .toList();
    }

    public void decide(UUID company, UUID user, UUID approvalId, Decision decision, String comment) {
        UUID requestId = jdbc.sql("SELECT request_id FROM approval_instances WHERE id = ? AND company_id = ?")
                .params(approvalId, company)
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        // la demande est toujours verrouillée en premier, comme pour l'annulation
        Request request = jdbc.sql("""
                        SELECT r.id, r.employee_id, e.user_id, r.leave_type_id, r.start_date, r.days, t.deducts_balance
                        FROM leave_requests r
                        JOIN employees e ON e.id = r.employee_id
                        JOIN leave_types t ON t.id = r.leave_type_id
                        WHERE r.id = ?
                        FOR UPDATE OF r""")
                .param(requestId)
                .query(Request.class)
                .single();
        Instance instance = jdbc.sql("SELECT id, workflow_id, current_step, status FROM approval_instances WHERE id = ?")
                .param(approvalId)
                .query(Instance.class)
                .single();
        if (!instance.status().equals("IN_PROGRESS")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette demande n'attend plus de décision");
        }
        var step = approvers.step(instance.workflowId(), instance.currentStep());
        if (!approvers.usersFor(step, company, request.employeeId()).contains(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous n'êtes pas le validateur de cette étape");
        }
        if (decision == Decision.REJECTED && step.refusalCommentRequired() && (comment == null || comment.isBlank())) {
            throw unprocessable("Le motif du refus est obligatoire");
        }
        jdbc.sql("""
                        INSERT INTO approval_actions (company_id, instance_id, step_position, actor_employee_id, decision, comment)
                        SELECT ?, ?, ?, id, ?, ? FROM employees WHERE user_id = ?""")
                .params(company, approvalId, step.position(), decision.name(), comment, user)
                .update();
        journal.audit(company, user, decision.name(), requestId);

        var movement = new BalanceService.Movement(company, requestId, request.employeeId(), request.leaveTypeId(),
                request.startDate().getYear(), request.days(), request.deductsBalance(), user);
        if (decision == Decision.REJECTED) {
            balances.release(movement);
            finish(approvalId, "REJECTED", requestId, "REFUSEE");
            journal.notify(company, Set.of(request.userId()), "REQUEST_REJECTED", requestId);
            return;
        }
        var next = approvers.nextStep(instance.workflowId(), step.position(), request.days());
        if (next.isPresent()) {
            jdbc.sql("UPDATE approval_instances SET current_step = ? WHERE id = ?")
                    .params(next.get().position(), approvalId)
                    .update();
            journal.notify(company, approvers.usersFor(next.get(), company, request.employeeId()),
                    "APPROVAL_REQUIRED", requestId);
            return;
        }
        balances.debit(movement);
        finish(approvalId, "APPROVED", requestId, "APPROUVEE");
        journal.notify(company, Set.of(request.userId()), "REQUEST_APPROVED", requestId);
    }

    private void finish(UUID instance, String instanceStatus, UUID request, String requestStatus) {
        jdbc.sql("UPDATE approval_instances SET status = ? WHERE id = ?").params(instanceStatus, instance).update();
        jdbc.sql("UPDATE leave_requests SET status = ? WHERE id = ?").params(requestStatus, request).update();
    }

    private static ResponseStatusException unprocessable(String message) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, message);
    }
}
