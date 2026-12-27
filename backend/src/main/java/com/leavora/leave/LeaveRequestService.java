package com.leavora.leave;

import com.leavora.notification.Journal;
import com.leavora.workflow.WorkflowEngine;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
class LeaveRequestService {
    private final JdbcClient jdbc;
    private final LeavePolicies policies;
    private final WorkingDayCalculator calculator;
    private final BalanceService balances;
    private final WorkflowEngine workflow;
    private final Journal journal;
    private final Clock clock;
    private final AttachmentService attachments;

    LeaveRequestService(JdbcClient jdbc, LeavePolicies policies, WorkingDayCalculator calculator,
                        BalanceService balances, WorkflowEngine workflow, Journal journal, Clock clock,
                        AttachmentService attachments) {
        this.jdbc = jdbc;
        this.policies = policies;
        this.calculator = calculator;
        this.balances = balances;
        this.workflow = workflow;
        this.journal = journal;
        this.clock = clock;
        this.attachments = attachments;
    }

    record Command(UUID leaveTypeId, LocalDate startDate, LocalDate endDate, boolean startHalfDay,
                   boolean endHalfDay, String reason, Set<UUID> attachmentIds) {
    }

    record LeaveRequestView(UUID id, String type, LocalDate startDate, LocalDate endDate, boolean startHalfDay,
                            boolean endHalfDay, BigDecimal days, String reason, String status) {
    }

    private record Owned(UUID employeeId, UUID userId, UUID leaveTypeId, LocalDate startDate, BigDecimal days,
                         String status, boolean deductsBalance) {
    }

    private static final String VIEW = """
            SELECT r.id, t.name AS type, r.start_date, r.end_date, r.start_half_day, r.end_half_day, r.days,
                   r.reason, r.status
            FROM leave_requests r
            JOIN leave_types t ON t.id = r.leave_type_id
            JOIN employees e ON e.id = r.employee_id
            """;

    LeaveRequestView submit(UUID company, UUID user, Command command) {
        if (command.startDate().isBefore(LocalDate.now(clock))) {
            throw unprocessable("La date de début est passée");
        }
        if (command.endDate().isBefore(command.startDate())) {
            throw unprocessable("La date de fin précède la date de début");
        }
        // un solde est ouvert par année : une période à cheval se saisit en deux demandes
        if (command.startDate().getYear() != command.endDate().getYear()
                || ChronoUnit.DAYS.between(command.startDate(), command.endDate()) > 366) {
            throw unprocessable("La demande doit rester dans une même année civile");
        }
        UUID employee = jdbc.sql("SELECT id FROM employees WHERE company_id = ? AND user_id = ? AND status = 'ACTIVE'")
                .params(company, user)
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> unprocessable("Aucune fiche employé active"));
        var policy = policies.applicable(company, user, command.leaveTypeId(), command.startDate())
                .orElseThrow(() -> unprocessable("Aucune politique de congé pour ce type"));
        if (policy.requiresAttachment() && command.attachmentIds().isEmpty()) {
            throw unprocessable("Ce type exige un justificatif");
        }
        BigDecimal days = days(company, command, policy.countingMode());
        if (days.signum() <= 0) {
            throw unprocessable("La période ne contient aucun jour à décompter");
        }

        UUID id = UUID.randomUUID();
        try {
            jdbc.sql("""
                            INSERT INTO leave_requests (id, company_id, employee_id, leave_type_id, policy_id, start_date,
                                                        end_date, start_half_day, end_half_day, days, reason, status)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'EN_ATTENTE')""")
                    .params(id, company, employee, command.leaveTypeId(), policy.id(), command.startDate(),
                            command.endDate(), command.startHalfDay(), command.endHalfDay(), days, command.reason())
                    .update();
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMessage()).contains("leave_requests_no_overlap")) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Vous avez déjà une demande sur cette période");
            }
            throw e;
        }
        attachments.attach(employee, id, command.attachmentIds());
        balances.reserve(new BalanceService.Movement(company, id, employee, command.leaveTypeId(),
                command.startDate().getYear(), days, policy.deductsBalance(), user));
        workflow.start(company, id, employee, days);
        journal.audit(company, user, "SUBMITTED", id);
        return jdbc.sql(VIEW + "WHERE r.id = ?").param(id).query(LeaveRequestView.class).single();
    }

    private BigDecimal days(UUID company, Command command, WorkingDayCalculator.CountingMode mode) {
        try {
            return calculator.count(command.startDate(), command.endDate(), command.startHalfDay(),
                    command.endHalfDay(), mode, policies.holidays(company, command.startDate(), command.endDate()));
        } catch (IllegalArgumentException e) {
            throw unprocessable(e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    List<LeaveRequestView> mine(UUID company, UUID user) {
        return jdbc.sql(VIEW + "WHERE r.company_id = ? AND e.user_id = ? ORDER BY r.start_date DESC")
                .params(company, user)
                .query(LeaveRequestView.class)
                .list();
    }

    /** Visible par son auteur, les RH et le validateur en cours ; sinon elle « n'existe pas ». */
    @Transactional(readOnly = true)
    LeaveRequestView get(UUID company, UUID user, boolean hr, UUID id) {
        boolean allowed = hr || workflow.canDecide(company, user, id);
        return jdbc.sql(VIEW + "WHERE r.id = ? AND r.company_id = ? AND (e.user_id = ? OR ?)")
                .params(id, company, user, allowed)
                .query(LeaveRequestView.class)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    void cancel(UUID company, UUID user, UUID id) {
        Owned request = jdbc.sql("""
                        SELECT r.employee_id, e.user_id, r.leave_type_id, r.start_date, r.days, r.status, t.deducts_balance
                        FROM leave_requests r
                        JOIN employees e ON e.id = r.employee_id
                        JOIN leave_types t ON t.id = r.leave_type_id
                        WHERE r.id = ? AND r.company_id = ? AND e.user_id = ?
                        FOR UPDATE OF r""")
                .params(id, company, user)
                .query(Owned.class)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var movement = new BalanceService.Movement(company, id, request.employeeId(), request.leaveTypeId(),
                request.startDate().getYear(), request.days(), request.deductsBalance(), user);
        switch (request.status()) {
            case "EN_ATTENTE" -> {
                balances.release(movement);
                workflow.cancel(id);
            }
            case "APPROUVEE" -> {
                if (!request.startDate().isAfter(LocalDate.now(clock))) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce congé a déjà commencé");
                }
                balances.credit(movement);
            }
            default -> throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette demande ne peut plus être annulée");
        }
        jdbc.sql("UPDATE leave_requests SET status = 'ANNULEE' WHERE id = ?").param(id).update();
        journal.audit(company, user, "CANCELLED", id);
    }

    private static ResponseStatusException unprocessable(String message) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, message);
    }
}
