package com.leavora.leave;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Seul endroit qui modifie les soldes ; chaque opération laisse un mouvement. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class BalanceService {
    private final JdbcClient jdbc;

    BalanceService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Ce qui concerne le solde d'une demande. */
    public record Movement(UUID companyId, UUID requestId, UUID employeeId, UUID leaveTypeId, int year,
                           BigDecimal days, boolean deductsBalance, UUID actorUserId) {
    }

    private record Balance(UUID id, BigDecimal available) {
    }

    public void reserve(Movement m) {
        if (!m.deductsBalance()) {
            return;
        }
        Balance balance = lock(m);
        if (balance.available().compareTo(m.days()) < 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Solde insuffisant : " + balance.available().stripTrailingZeros().toPlainString() + " jour(s) disponible(s)");
        }
        apply(m, balance, "pending = pending + :days", "RESERVATION");
    }

    public void release(Movement m) {
        change(m, "pending = pending - :days", "RELEASE");
    }

    public void debit(Movement m) {
        change(m, "pending = pending - :days, taken = taken + :days", "DEBIT");
    }

    public void credit(Movement m) {
        change(m, "taken = taken - :days", "CREDIT");
    }

    private void change(Movement m, String assignment, String kind) {
        if (m.deductsBalance()) {
            apply(m, lock(m), assignment, kind);
        }
    }

    /** Verrouille la ligne : deux demandes simultanées ne peuvent pas dépenser les mêmes jours. */
    private Balance lock(Movement m) {
        return jdbc.sql("""
                        SELECT id, acquired + carried_over + adjusted - taken - pending AS available
                        FROM leave_balances
                        WHERE company_id = ? AND employee_id = ? AND leave_type_id = ? AND year = ?
                        FOR UPDATE""")
                .params(m.companyId(), m.employeeId(), m.leaveTypeId(), m.year())
                .query(Balance.class)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Aucun solde ouvert pour " + m.year()));
    }

    private void apply(Movement m, Balance balance, String assignment, String kind) {
        jdbc.sql("UPDATE leave_balances SET " + assignment + ", lock_version = lock_version + 1 WHERE id = :id")
                .param("days", m.days())
                .param("id", balance.id())
                .update();
        jdbc.sql("""
                        INSERT INTO leave_balance_transactions (company_id, balance_id, request_id, kind, days, created_by)
                        VALUES (?, ?, ?, ?, ?, ?)""")
                .params(m.companyId(), balance.id(), m.requestId(), kind, m.days(), m.actorUserId())
                .update();
    }
}
