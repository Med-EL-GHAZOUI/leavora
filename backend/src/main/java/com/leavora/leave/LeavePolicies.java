package com.leavora.leave;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class LeavePolicies {
    private final JdbcClient jdbc;

    LeavePolicies(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Policy(UUID id, WorkingDayCalculator.CountingMode countingMode, boolean deductsBalance,
                  boolean requiresAttachment) {
    }

    Optional<Policy> applicable(UUID company, UUID user, UUID leaveType, LocalDate date) {
        return jdbc.sql("""
                        SELECT p.id, p.counting_mode, t.deducts_balance, t.requires_attachment
                        FROM leave_policy_assignments a
                        JOIN leave_policies p ON p.id = a.policy_id
                        JOIN leave_types t ON t.id = p.leave_type_id
                        JOIN employees e ON e.id = a.employee_id
                        WHERE a.company_id = :company AND e.user_id = :user AND t.id = :type AND t.active
                          AND :date >= a.date_from AND (a.date_to IS NULL OR :date <= a.date_to)
                          AND p.valid_from <= :date
                        ORDER BY p.valid_from DESC, p.version DESC
                        LIMIT 1""")
                .param("company", company)
                .param("user", user)
                .param("type", leaveType)
                .param("date", date)
                .query(Policy.class)
                .optional();
    }

    Set<LocalDate> holidays(UUID company, LocalDate from, LocalDate to) {
        return Set.copyOf(jdbc.sql("SELECT date FROM holidays WHERE company_id = ? AND date BETWEEN ? AND ?")
                .params(company, from, to)
                .query(LocalDate.class)
                .list());
    }
}
