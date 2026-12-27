package com.leavora.workflow;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Qui a le droit de décider à une étape donnée. */
@Component
class Approvers {
    private final JdbcClient jdbc;
    private final Clock clock;

    Approvers(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    record Step(int position, String approverKind, UUID approverUserId, boolean delegable,
                boolean refusalCommentRequired) {
    }

    /** Première étape applicable après {@code after}, selon la durée de la demande. */
    Optional<Step> nextStep(UUID workflow, int after, BigDecimal days) {
        return jdbc.sql("""
                        SELECT position, approver_kind, approver_user_id, delegable, refusal_comment_required
                        FROM workflow_steps
                        WHERE workflow_id = ? AND position > ? AND min_days <= ?
                        ORDER BY position LIMIT 1""")
                .params(workflow, after, days)
                .query(Step.class)
                .optional();
    }

    Step step(UUID workflow, int position) {
        return jdbc.sql("""
                        SELECT position, approver_kind, approver_user_id, delegable, refusal_comment_required
                        FROM workflow_steps WHERE workflow_id = ? AND position = ?""")
                .params(workflow, position)
                .query(Step.class)
                .single();
    }

    /** Comptes autorisés, délégués compris. Le demandeur ne valide jamais sa propre demande. */
    Set<UUID> usersFor(Step step, UUID company, UUID requesterEmployee) {
        List<UUID> holders = switch (step.approverKind()) {
            case "DIRECT_MANAGER" -> ids("""
                    SELECT m.user_id FROM employees e JOIN employees m ON m.id = e.manager_id
                    WHERE e.company_id = ? AND e.id = ?""", company, requesterEmployee);
            case "UPPER_MANAGER" -> ids("""
                    SELECT u.user_id FROM employees e
                    JOIN employees m ON m.id = e.manager_id
                    JOIN employees u ON u.id = m.manager_id
                    WHERE e.company_id = ? AND e.id = ?""", company, requesterEmployee);
            case "HR" -> ids("""
                    SELECT u.id FROM users u JOIN user_roles r ON r.user_id = u.id
                    WHERE u.company_id = ? AND r.role = 'HR'""", company);
            default -> ids("SELECT id FROM users WHERE company_id = ? AND id = ?", company, step.approverUserId());
        };
        Set<UUID> users = new HashSet<>(holders);
        if (step.delegable()) {
            LocalDate today = LocalDate.now(clock);
            holders.forEach(holder -> users.addAll(ids("""
                    SELECT delegate.user_id FROM delegations d
                    JOIN employees owner ON owner.id = d.from_employee_id
                    JOIN employees delegate ON delegate.id = d.to_employee_id
                    WHERE d.company_id = ? AND owner.user_id = ? AND ? BETWEEN d.date_from AND d.date_to""",
                    company, holder, today)));
        }
        Set<UUID> active = new HashSet<>(ids("""
                SELECT u.id FROM users u JOIN employees e ON e.user_id = u.id
                WHERE u.company_id = ? AND u.active AND e.id <> ?""", company, requesterEmployee));
        users.retainAll(active);
        return users;
    }

    private List<UUID> ids(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query(UUID.class).list().stream().filter(id -> id != null).toList();
    }
}
