package com.leavora;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.leavora.leave.WorkingDayCalculator;
import com.leavora.leave.WorkingDayCalculator.CountingMode;
import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WorkingDayCalculatorTest {
    private final WorkingDayCalculator calculator = new WorkingDayCalculator();
    private final LocalDate wednesday = LocalDate.of(2027, 8, 18);
    private final LocalDate tuesday = LocalDate.of(2027, 8, 24);
    private final Set<LocalDate> holidays = Set.of(LocalDate.of(2027, 8, 20));

    private String count(LocalDate from, LocalDate to, boolean startHalf, boolean endHalf, CountingMode mode) {
        return calculator.count(from, to, startHalf, endHalf, mode, holidays).toPlainString();
    }

    @Test
    void excludesWeekendAndHoliday() {
        assertThat(count(wednesday, tuesday, false, false, CountingMode.WORKING)).isEqualTo("4");
    }

    @Test
    void countsEveryDayInCalendarMode() {
        assertThat(count(wednesday, tuesday, false, false, CountingMode.CALENDAR)).isEqualTo("7");
    }

    @Test
    void removesHalfDaysOnlyOnCountedDays() {
        assertThat(count(wednesday, tuesday, true, true, CountingMode.WORKING)).isEqualTo("3.0");
        assertThat(count(LocalDate.of(2027, 8, 20), tuesday, true, false, CountingMode.WORKING)).isEqualTo("2");
    }

    @Test
    void rejectsInvalidPeriods() {
        assertThatIllegalArgumentException().isThrownBy(() -> count(tuesday, wednesday, false, false, CountingMode.WORKING));
        assertThatIllegalArgumentException().isThrownBy(() -> count(wednesday, wednesday, true, true, CountingMode.WORKING));
    }
}
