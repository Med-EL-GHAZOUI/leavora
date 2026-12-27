package com.leavora.employee;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/** Repository volontairement réduit : aucune lecture sans companyId. */
interface EmployeeRepository extends Repository<Employee, UUID> {
    Page<Employee> findByCompanyId(UUID companyId, Pageable pageable);

    Optional<Employee> findByIdAndCompanyId(UUID id, UUID companyId);
}
