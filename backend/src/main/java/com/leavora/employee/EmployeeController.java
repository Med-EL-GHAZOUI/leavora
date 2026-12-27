package com.leavora.employee;

import com.leavora.security.Tenant;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employees")
class EmployeeController {
    private final EmployeeRepository employees;

    EmployeeController(EmployeeRepository employees) {
        this.employees = employees;
    }

    record EmployeePage(List<Employee> items, long total) {
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('HR', 'COMPANY_ADMIN')")
    EmployeePage list(@AuthenticationPrincipal Jwt jwt,
                      @RequestParam(defaultValue = "0") int page,
                      @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by("lastName", "firstName"));
        var result = employees.findByCompanyId(Tenant.companyId(jwt), pageable);
        return new EmployeePage(result.getContent(), result.getTotalElements());
    }
}
