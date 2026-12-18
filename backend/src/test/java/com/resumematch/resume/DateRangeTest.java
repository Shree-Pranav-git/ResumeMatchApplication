package com.resumematch.resume;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.YearMonth;
import java.util.List;

import org.junit.jupiter.api.Test;

class DateRangeTest {

    static final YearMonth NOW = YearMonth.of(2026, 12);

    static Experience job(String start, String end) {
        return new Experience("Dev", "Acme", start, end, List.of());
    }

    @Test
    void countsMonthsInclusively() {
        assertThat(DateRange.of(job("2021-01", "2021-12"), NOW).months()).isEqualTo(12);
        assertThat(DateRange.of(job("2021", "2021"), NOW).months()).isEqualTo(12);
        assertThat(DateRange.of(job("2025-01", "present"), NOW).months()).isEqualTo(24);
    }

    @Test
    void overlappingJobsAreCountedOnce() {
        // 2019-07..2022-02 and 2022-03..present (2026-12) are back to back: 7.5 years total.
        double years = DateRange.totalYears(List.of(
                DateRange.of(job("2022-03", "present"), NOW),
                DateRange.of(job("2019-07", "2022-02"), NOW)));
        assertThat(years).isEqualTo(7.5);

        // A side project fully inside another job adds nothing.
        double withOverlap = DateRange.totalYears(List.of(
                DateRange.of(job("2020-01", "2021-12"), NOW),
                DateRange.of(job("2020-06", "2020-12"), NOW)));
        assertThat(withOverlap).isEqualTo(2.0);
    }

    @Test
    void gapsAreNotCounted() {
        double years = DateRange.totalYears(List.of(
                DateRange.of(job("2018-01", "2018-12"), NOW),
                DateRange.of(job("2020-01", "2020-12"), NOW)));
        assertThat(years).isEqualTo(2.0);
    }

    @Test
    void reportsImpossibleDates() {
        List<String> problems = DateRange.checkExperienceDates(List.of(
                job("2023-05", "2021-01"), job("2027-03", "present"), job("2020-01", "2021-01")), NOW);
        assertThat(problems).hasSize(2);
        assertThat(problems.get(0)).contains("experiences[0]").contains("after endDate");
        assertThat(problems.get(1)).contains("experiences[1]").contains("future");
    }

    @Test
    void datePatternsAcceptOnlyExpectedFormats() {
        assertThat("2021-03").matches(DateRange.DATE_REGEX);
        assertThat("2021").matches(DateRange.DATE_REGEX);
        assertThat("Mar 2021").doesNotMatch(DateRange.DATE_REGEX);
        assertThat("2021-13").doesNotMatch(DateRange.DATE_REGEX);
        assertThat("Present").matches(DateRange.END_DATE_REGEX);
    }
}
