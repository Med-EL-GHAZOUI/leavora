package com.leavora.leave;

import com.leavora.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
class LeaveController {

    record PreviewRequest(@NotNull LocalDate startDate, @NotNull LocalDate endDate,
                          boolean startHalfDay, boolean endHalfDay) {
    }

    record Preview(BigDecimal days) {
    }

    record Balance(String type, int year, BigDecimal acquired, BigDecimal taken, BigDecimal pending,
                   BigDecimal available) {
    }

    private final JdbcClient jdbc;
    private final WorkingDayCalculator calculator;

    LeaveController(JdbcClient jdbc, WorkingDayCalculator calculator) {
        this.jdbc = jdbc;
        this.calculator = calculator;
    }

    /** Décompte en jours ouvrables ; le mode de la politique sera appliqué avec les demandes. */
    @PostMapping("/leave-requests/preview")
    Preview preview(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PreviewRequest request) {
        if (ChronoUnit.DAYS.between(request.startDate(), request.endDate()) > 366) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Période supérieure à un an");
        }
        Set<LocalDate> holidays = Set.copyOf(jdbc.sql("""
                        SELECT date FROM holidays
                        WHERE company_id = :company AND date BETWEEN :from AND :to""")
                .param("company", Tenant.companyId(jwt))
                .param("from", request.startDate())
                .param("to", request.endDate())
                .query(LocalDate.class)
                .list());
        try {
            return new Preview(calculator.count(request.startDate(), request.endDate(), request.startHalfDay(),
                    request.endHalfDay(), WorkingDayCalculator.CountingMode.WORKING, holidays));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @GetMapping("/leave-balances/me")
    List<Balance> myBalances(@AuthenticationPrincipal Jwt jwt) {
        return jdbc.sql("""
                        SELECT t.name AS type, b.year, b.acquired, b.taken, b.pending,
                               b.acquired + b.carried_over + b.adjusted - b.taken - b.pending AS available
                        FROM leave_balances b
                        JOIN employees e ON e.id = b.employee_id
                        JOIN leave_types t ON t.id = b.leave_type_id
                        WHERE b.company_id = :company AND e.user_id = :user
                        ORDER BY b.year DESC, t.name""")
                .param("company", Tenant.companyId(jwt))
                .param("user", Tenant.userId(jwt))
                .query(Balance.class)
                .list();
    }
}
