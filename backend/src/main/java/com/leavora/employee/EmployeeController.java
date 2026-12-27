package com.leavora.employee;

import com.leavora.common.Api;
import com.leavora.security.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employees")
@PreAuthorize("hasAnyRole('HR', 'COMPANY_ADMIN')")
class EmployeeController {
    private final EmployeeRepository employees;
    private final EmployeeService service;

    EmployeeController(EmployeeRepository employees, EmployeeService service) {
        this.employees = employees;
        this.service = service;
    }

    record EmployeePage(List<Employee> items, long total) {
    }

    record EmployeeRequest(@NotBlank @Size(max = 40) String matricule, @NotBlank @Size(max = 80) String firstName,
                           @NotBlank @Size(max = 80) String lastName, @Size(max = 40) String phone,
                           @Size(max = 120) String position, @NotNull UUID departmentId, UUID managerId,
                           @NotNull LocalDate hireDate, @Email String email, Set<String> roles) {
        EmployeeService.Fields fields() {
            return new EmployeeService.Fields(matricule, firstName, lastName, phone, position, departmentId,
                    managerId, hireDate);
        }
    }

    record ActiveRequest(boolean active) {
    }

    @GetMapping
    EmployeePage list(@AuthenticationPrincipal Jwt jwt,
                      @RequestParam(defaultValue = "0") int page,
                      @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by("lastName", "firstName"));
        var result = employees.findByCompanyId(Tenant.companyId(jwt), pageable);
        return new EmployeePage(result.getContent(), result.getTotalElements());
    }

    @GetMapping("/{id}")
    Employee get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return employees.findByIdAndCompanyId(id, Tenant.companyId(jwt)).orElseThrow(Api::notFound);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Employee create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody EmployeeRequest body) {
        return get(jwt, service.create(jwt, body.fields(), body.email(), body.roles()));
    }

    /** L'e-mail et les rôles se gèrent sur /users. */
    @PutMapping("/{id}")
    Employee update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                    @Valid @RequestBody EmployeeRequest body) {
        service.update(jwt, id, body.fields());
        return get(jwt, id);
    }

    @PutMapping("/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void active(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ActiveRequest body) {
        service.setActive(jwt, id, body.active());
    }
}
