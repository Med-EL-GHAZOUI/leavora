package com.leavora.employee;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "employees")
public class Employee {
    @Id
    private UUID id;
    @Column(name = "company_id")
    private UUID companyId;
    private String matricule;
    @Column(name = "first_name")
    private String firstName;
    @Column(name = "last_name")
    private String lastName;
    private String position;
    @Column(name = "hire_date")
    private LocalDate hireDate;

    protected Employee() {
    }

    public UUID getId() { return id; }
    public String getMatricule() { return matricule; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getPosition() { return position; }
    public LocalDate getHireDate() { return hireDate; }
}
