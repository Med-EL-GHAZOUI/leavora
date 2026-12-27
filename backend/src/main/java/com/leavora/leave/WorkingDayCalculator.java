package com.leavora.leave;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class WorkingDayCalculator {
    private static final BigDecimal HALF = new BigDecimal("0.5");

    public enum CountingMode { WORKING, CALENDAR }

    public BigDecimal count(LocalDate start, LocalDate end, boolean startHalfDay, boolean endHalfDay,
                            CountingMode mode, Set<LocalDate> holidays) {
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("La date de fin précède la date de début");
        }
        if (start.equals(end) && startHalfDay && endHalfDay) {
            throw new IllegalArgumentException("Une seule demi-journée est possible sur un même jour");
        }
        BigDecimal total = BigDecimal.valueOf(start.datesUntil(end.plusDays(1))
                .filter(day -> counts(day, mode, holidays))
                .count());
        if (startHalfDay && counts(start, mode, holidays)) {
            total = total.subtract(HALF);
        }
        if (endHalfDay && counts(end, mode, holidays)) {
            total = total.subtract(HALF);
        }
        return total;
    }

    private boolean counts(LocalDate day, CountingMode mode, Set<LocalDate> holidays) {
        if (mode == CountingMode.CALENDAR) {
            return true;
        }
        DayOfWeek weekDay = day.getDayOfWeek();
        return weekDay != DayOfWeek.SATURDAY && weekDay != DayOfWeek.SUNDAY && !holidays.contains(day);
    }
}
