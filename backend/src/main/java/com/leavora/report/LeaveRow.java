package com.leavora.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

record LeaveRow(String matricule, String employee, String department, String type, LocalDate startDate,
                LocalDate endDate, BigDecimal days, String status) {
    static final List<String> HEADERS =
            List.of("Matricule", "Employé", "Département", "Type", "Du", "Au", "Jours", "Statut");
}
