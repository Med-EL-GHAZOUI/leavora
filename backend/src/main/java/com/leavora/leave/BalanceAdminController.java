package com.leavora.leave;

import com.leavora.common.Api;
import com.leavora.notification.Journal;
import com.leavora.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('HR', 'COMPANY_ADMIN')")
@Transactional
class BalanceAdminController {
    private final JdbcClient jdbc;
    private final BalanceAccrual accrual;
    private final Journal journal;
    private final Clock clock;

    BalanceAdminController(JdbcClient jdbc, BalanceAccrual accrual, Journal journal, Clock clock) {
        this.jdbc = jdbc;
        this.accrual = accrual;
        this.journal = journal;
        this.clock = clock;
    }

    record YearRequest(@Min(2000) @Max(2100) int year) {
    }

    record MonthRequest(@Min(2000) @Max(2100) int year, @Min(1) @Max(12) int month) {
    }

    record Adjustment(@NotNull UUID employeeId, @NotNull UUID leaveTypeId, @Min(2000) @Max(2100) int year,
                      @NotNull @Digits(integer = 3, fraction = 2) BigDecimal days,
                      @NotBlank @Size(max = 500) String reason) {
    }

    record Result(int balances) {
    }

    record Balance(UUID id, UUID leaveTypeId, String type, int year, BigDecimal acquired, BigDecimal carriedOver,
                   BigDecimal adjusted, BigDecimal taken, BigDecimal pending, BigDecimal available) {
    }

    record Movement(String kind, BigDecimal days, String reason, UUID requestId, OffsetDateTime createdAt) {
    }

    private record Locked(UUID id, BigDecimal available) {
    }

    @PostMapping("/leave-balances/open")
    Result open(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody YearRequest body) {
        return new Result(accrual.open(Tenant.companyId(jwt), body.year()));
    }

    @PostMapping("/leave-balances/accrue")
    Result accrue(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody MonthRequest body) {
        if (YearMonth.of(body.year(), body.month()).atEndOfMonth().isAfter(LocalDate.now(clock))) {
            throw Api.unprocessable("Ce mois n'est pas terminé");
        }
        return new Result(accrual.accrue(Tenant.companyId(jwt), body.year(), body.month(), Tenant.userId(jwt)));
    }

    /** {@code year} est l'année dont on reporte le reste. */
    @PostMapping("/leave-balances/carry-over")
    Result carryOver(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody YearRequest body) {
        if (body.year() >= LocalDate.now(clock).getYear()) {
            throw Api.unprocessable("Le report se fait une fois l'année terminée");
        }
        return new Result(accrual.carryOver(Tenant.companyId(jwt), body.year(), Tenant.userId(jwt)));
    }

    @PostMapping("/leave-balances/adjustments")
    Balance adjust(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Adjustment body) {
        UUID company = Tenant.companyId(jwt);
        UUID actor = Tenant.userId(jwt);
        if (body.days().signum() == 0) {
            throw Api.unprocessable("La correction ne peut pas être nulle");
        }
        boolean own = jdbc.sql("SELECT EXISTS (SELECT 1 FROM employees WHERE id = ? AND user_id = ?)")
                .params(body.employeeId(), actor).query(Boolean.class).single();
        if (own) {
            throw Api.forbidden("Vous ne pouvez pas corriger votre propre solde");
        }
        Locked balance = jdbc.sql("""
                        SELECT id, acquired + carried_over + adjusted - taken - pending AS available
                        FROM leave_balances
                        WHERE company_id = ? AND employee_id = ? AND leave_type_id = ? AND year = ? FOR UPDATE""")
                .params(company, body.employeeId(), body.leaveTypeId(), body.year())
                .query(Locked.class)
                .optional()
                .orElseThrow(() -> Api.unprocessable("Aucun solde ouvert pour " + body.year()));
        if (balance.available().add(body.days()).signum() < 0) {
            throw Api.unprocessable("Le solde disponible deviendrait négatif");
        }
        jdbc.sql("UPDATE leave_balances SET adjusted = adjusted + ?, lock_version = lock_version + 1 WHERE id = ?")
                .params(body.days(), balance.id())
                .update();
        jdbc.sql("""
                        INSERT INTO leave_balance_transactions (company_id, balance_id, kind, days, reason, created_by)
                        VALUES (?, ?, 'ADJUSTMENT', ?, ?, ?)""")
                .params(company, balance.id(), body.days(), body.reason().strip(), actor)
                .update();
        journal.audit(company, actor, "ADJUSTED", "leave_balance", balance.id());
        return of(company, body.employeeId()).stream().filter(b -> b.id().equals(balance.id())).findFirst().orElseThrow();
    }

    @GetMapping("/employees/{employee}/leave-balances")
    List<Balance> balances(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID employee) {
        return of(Tenant.companyId(jwt), employee);
    }

    @GetMapping("/leave-balances/{id}/transactions")
    List<Movement> movements(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return jdbc.sql("""
                        SELECT kind, days, reason, request_id, created_at FROM leave_balance_transactions
                        WHERE company_id = ? AND balance_id = ? ORDER BY created_at DESC""")
                .params(Tenant.companyId(jwt), id)
                .query(Movement.class)
                .list();
    }

    private List<Balance> of(UUID company, UUID employee) {
        return jdbc.sql("""
                        SELECT b.id, t.id AS leave_type_id, t.name AS type, b.year, b.acquired, b.carried_over,
                               b.adjusted, b.taken, b.pending,
                               b.acquired + b.carried_over + b.adjusted - b.taken - b.pending AS available
                        FROM leave_balances b JOIN leave_types t ON t.id = b.leave_type_id
                        WHERE b.company_id = ? AND b.employee_id = ? ORDER BY b.year DESC, t.name""")
                .params(company, employee)
                .query(Balance.class)
                .list();
    }
}
