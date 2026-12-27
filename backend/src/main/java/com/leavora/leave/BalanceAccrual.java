package com.leavora.leave;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Ouverture, acquisition mensuelle et report des soldes. Chaque traitement peut être rejoué sans effet. */
@Service
public class BalanceAccrual {
    private static final Logger log = LoggerFactory.getLogger(BalanceAccrual.class);

    private final JdbcClient jdbc;
    private final Clock clock;
    private final TransactionTemplate transaction;

    BalanceAccrual(JdbcClient jdbc, Clock clock, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.transaction = transaction;
    }

    private record Due(UUID id, UUID employeeId, UUID leaveTypeId, int accruedMonth) {
    }

    private record Target(UUID id, UUID employeeId, UUID leaveTypeId) {
    }

    /** Crée les soldes manquants des employés actifs qui ont une politique cette année-là. */
    @Transactional
    public int open(UUID company, int year) {
        return jdbc.sql("""
                        INSERT INTO leave_balances (company_id, employee_id, leave_type_id, year)
                        SELECT DISTINCT a.company_id, a.employee_id, p.leave_type_id, CAST(:year AS int)
                        FROM leave_policy_assignments a
                        JOIN leave_policies p ON p.id = a.policy_id
                        JOIN leave_types t ON t.id = p.leave_type_id
                        JOIN employees e ON e.id = a.employee_id
                        WHERE a.company_id = :company AND e.status = 'ACTIVE' AND t.deducts_balance AND t.active
                          AND a.date_from <= :last AND (a.date_to IS NULL OR a.date_to >= :first)
                        ON CONFLICT (employee_id, leave_type_id, year) DO NOTHING""")
                .param("year", year)
                .param("company", company)
                .param("first", LocalDate.of(year, 1, 1))
                .param("last", LocalDate.of(year, 12, 31))
                .update();
    }

    /**
     * Crédite les mois pas encore acquis jusqu'à {@code month} inclus.
     * Un mois compte si l'employé est entré au plus tard le 15.
     */
    @Transactional
    public int accrue(UUID company, int year, int month, UUID actor) {
        List<Due> due = jdbc.sql("""
                        SELECT b.id, b.employee_id, b.leave_type_id, b.accrued_month
                        FROM leave_balances b JOIN employees e ON e.id = b.employee_id
                        WHERE b.company_id = ? AND b.year = ? AND b.accrued_month < ? AND e.status = 'ACTIVE'
                        ORDER BY b.id FOR UPDATE OF b""")
                .params(company, year, month)
                .query(Due.class)
                .list();
        for (Due balance : due) {
            BigDecimal days = BigDecimal.ZERO;
            for (int m = balance.accruedMonth() + 1; m <= month; m++) {
                days = days.add(monthlyDays(balance, YearMonth.of(year, m)));
            }
            jdbc.sql("UPDATE leave_balances SET acquired = acquired + ?, accrued_month = ?, lock_version = lock_version + 1 WHERE id = ?")
                    .params(days, month, balance.id())
                    .update();
            if (days.signum() > 0) {
                movement(company, balance.id(), "ACQUISITION", days,
                        "Acquisition jusqu'à " + YearMonth.of(year, month), actor);
            }
        }
        return due.size();
    }

    /** Reporte le reste de {@code fromYear}, dans la limite prévue par la politique. */
    @Transactional
    public int carryOver(UUID company, int fromYear, UUID actor) {
        open(company, fromYear + 1);
        accrue(company, fromYear, 12, actor);
        List<Target> targets = jdbc.sql("""
                        SELECT id, employee_id, leave_type_id FROM leave_balances
                        WHERE company_id = ? AND year = ? AND NOT carry_over_done ORDER BY id FOR UPDATE""")
                .params(company, fromYear + 1)
                .query(Target.class)
                .list();
        for (Target target : targets) {
            BigDecimal remaining = jdbc.sql("""
                            SELECT acquired + carried_over + adjusted - taken - pending FROM leave_balances
                            WHERE employee_id = ? AND leave_type_id = ? AND year = ? FOR UPDATE""")
                    .params(target.employeeId(), target.leaveTypeId(), fromYear)
                    .query(BigDecimal.class)
                    .optional()
                    .orElse(BigDecimal.ZERO);
            BigDecimal limit = jdbc.sql("""
                            SELECT p.max_carry_over FROM leave_policy_assignments a
                            JOIN leave_policies p ON p.id = a.policy_id
                            WHERE a.employee_id = :employee AND p.leave_type_id = :type AND a.date_from <= :date
                              AND (a.date_to IS NULL OR a.date_to >= :date)
                            ORDER BY p.version DESC LIMIT 1""")
                    .param("employee", target.employeeId())
                    .param("type", target.leaveTypeId())
                    .param("date", LocalDate.of(fromYear, 12, 31))
                    .query(BigDecimal.class)
                    .optional()
                    .orElse(BigDecimal.ZERO);
            BigDecimal days = remaining.min(limit).max(BigDecimal.ZERO);
            jdbc.sql("UPDATE leave_balances SET carried_over = carried_over + ?, carry_over_done = true, lock_version = lock_version + 1 WHERE id = ?")
                    .params(days, target.id())
                    .update();
            if (days.signum() > 0) {
                movement(company, target.id(), "CARRY_OVER", days, "Report de " + fromYear, actor);
            }
        }
        return targets.size();
    }

    /** Report de l'an passé puis mois écoulés : rattrape aussi les nuits où le serveur était arrêté. */
    @Scheduled(cron = "${leavora.accrual-cron}", zone = "Africa/Casablanca")
    void nightly() {
        LocalDate today = LocalDate.now(clock);
        List<UUID> companies = jdbc.sql("SELECT id FROM companies WHERE status = 'ACTIVE'").query(UUID.class).list();
        for (UUID company : companies) {
            try {
                transaction.executeWithoutResult(status -> run(company, today));
            } catch (RuntimeException e) {
                log.error("Soldes non mis à jour pour l'entreprise {}", company, e);
            }
        }
    }

    void run(UUID company, LocalDate today) {
        carryOver(company, today.getYear() - 1, null);
        if (today.getMonthValue() > 1) {
            accrue(company, today.getYear(), today.getMonthValue() - 1, null);
        }
    }

    private BigDecimal monthlyDays(Due balance, YearMonth month) {
        return jdbc.sql("""
                        SELECT p.days_per_month FROM leave_policy_assignments a
                        JOIN leave_policies p ON p.id = a.policy_id
                        JOIN employees e ON e.id = a.employee_id
                        WHERE a.employee_id = :employee AND p.leave_type_id = :type AND e.hire_date <= :middle
                          AND a.date_from <= :end AND (a.date_to IS NULL OR a.date_to >= :end) AND p.valid_from <= :end
                        ORDER BY p.version DESC LIMIT 1""")
                .param("employee", balance.employeeId())
                .param("type", balance.leaveTypeId())
                .param("middle", month.atDay(15))
                .param("end", month.atEndOfMonth())
                .query(BigDecimal.class)
                .optional()
                .orElse(BigDecimal.ZERO);
    }

    private void movement(UUID company, UUID balance, String kind, BigDecimal days, String reason, UUID actor) {
        jdbc.sql("""
                        INSERT INTO leave_balance_transactions (company_id, balance_id, kind, days, reason, created_by)
                        VALUES (?, ?, ?, ?, ?, ?)""")
                .params(company, balance, kind, days, reason, actor)
                .update();
    }
}
