package com.leavora.leave;

import com.leavora.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
class LeaveController {

    record PreviewRequest(UUID leaveTypeId, @NotNull LocalDate startDate, @NotNull LocalDate endDate,
                          boolean startHalfDay, boolean endHalfDay) {
    }

    record Preview(BigDecimal days) {
    }

    record SubmitRequest(@NotNull UUID leaveTypeId, @NotNull LocalDate startDate, @NotNull LocalDate endDate,
                         boolean startHalfDay, boolean endHalfDay, @Size(max = 1000) String reason,
                         @Size(max = 5) Set<@NotNull UUID> attachmentIds) {
    }

    record LeaveType(UUID id, String code, String name) {
    }

    record Balance(String type, int year, BigDecimal acquired, BigDecimal carriedOver, BigDecimal adjusted,
                   BigDecimal taken, BigDecimal pending, BigDecimal available) {
    }

    private final JdbcClient jdbc;
    private final WorkingDayCalculator calculator;
    private final LeavePolicies policies;
    private final LeaveRequestService requests;

    LeaveController(JdbcClient jdbc, WorkingDayCalculator calculator, LeavePolicies policies,
                    LeaveRequestService requests) {
        this.jdbc = jdbc;
        this.calculator = calculator;
        this.policies = policies;
        this.requests = requests;
    }

    @GetMapping("/leave-types")
    List<LeaveType> types(@AuthenticationPrincipal Jwt jwt) {
        return jdbc.sql("SELECT id, code, name FROM leave_types WHERE company_id = ? AND active ORDER BY name")
                .param(Tenant.companyId(jwt))
                .query(LeaveType.class)
                .list();
    }

    /** Avec un type, applique le mode de sa politique ; sans type, compte en jours ouvrables. */
    @PostMapping("/leave-requests/preview")
    Preview preview(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PreviewRequest request) {
        if (ChronoUnit.DAYS.between(request.startDate(), request.endDate()) > 366) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Période supérieure à un an");
        }
        UUID company = Tenant.companyId(jwt);
        var mode = request.leaveTypeId() == null ? WorkingDayCalculator.CountingMode.WORKING
                : policies.applicable(company, Tenant.userId(jwt), request.leaveTypeId(), request.startDate())
                        .map(LeavePolicies.Policy::countingMode)
                        .orElse(WorkingDayCalculator.CountingMode.WORKING);
        try {
            return new Preview(calculator.count(request.startDate(), request.endDate(), request.startHalfDay(),
                    request.endHalfDay(), mode, policies.holidays(company, request.startDate(), request.endDate())));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @PostMapping("/leave-requests")
    @ResponseStatus(HttpStatus.CREATED)
    LeaveRequestService.LeaveRequestView submit(@AuthenticationPrincipal Jwt jwt,
                                                @Valid @RequestBody SubmitRequest body) {
        return requests.submit(Tenant.companyId(jwt), Tenant.userId(jwt), new LeaveRequestService.Command(
                body.leaveTypeId(), body.startDate(), body.endDate(), body.startHalfDay(), body.endHalfDay(),
                body.reason(), body.attachmentIds() == null ? Set.of() : body.attachmentIds()));
    }

    @GetMapping("/leave-requests")
    List<LeaveRequestService.LeaveRequestView> mine(@AuthenticationPrincipal Jwt jwt) {
        return requests.mine(Tenant.companyId(jwt), Tenant.userId(jwt));
    }

    @GetMapping("/leave-requests/{id}")
    LeaveRequestService.LeaveRequestView get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        boolean hr = jwt.getClaimAsStringList("roles").contains("HR");
        return requests.get(Tenant.companyId(jwt), Tenant.userId(jwt), hr, id);
    }

    @PostMapping("/leave-requests/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        requests.cancel(Tenant.companyId(jwt), Tenant.userId(jwt), id);
    }

    @GetMapping("/leave-balances/me")
    List<Balance> myBalances(@AuthenticationPrincipal Jwt jwt) {
        return jdbc.sql("""
                        SELECT t.name AS type, b.year, b.acquired, b.carried_over, b.adjusted, b.taken, b.pending,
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
