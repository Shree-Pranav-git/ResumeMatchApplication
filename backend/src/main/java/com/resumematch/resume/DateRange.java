package com.resumematch.resume;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Date helpers for experience entries, plus the "how many years" maths used by matching.
 * "2021" alone is read as January for a start date and December for an end date.
 */
public record DateRange(YearMonth start, YearMonth end) {

    public static final String DATE_REGEX = "^\\d{4}(-(0[1-9]|1[0-2]))?$";
    public static final String END_DATE_REGEX = "^(\\d{4}(-(0[1-9]|1[0-2]))?|(?i:present))$";

    public static DateRange of(Experience e, YearMonth now) {
        return new DateRange(parse(e.startDate(), false, now), parse(e.endDate(), true, now));
    }

    static YearMonth parse(String value, boolean isEnd, YearMonth now) {
        String v = value.trim();
        if (v.equalsIgnoreCase("present")) return now;
        if (v.length() == 4) return YearMonth.of(Integer.parseInt(v), isEnd ? 12 : 1);
        return YearMonth.parse(v);
    }

    /** Inclusive month count: 2021-01 to 2021-12 is 12 months. */
    public long months() {
        return Math.max(0, end.getYear() * 12L + end.getMonthValue() - (start.getYear() * 12L + start.getMonthValue()) + 1);
    }

    /**
     * Total years covered by the ranges, counting overlapping months once. Two jobs held at the
     * same time in 2020 count as one year of experience, not two.
     */
    public static double totalYears(List<DateRange> ranges) {
        List<DateRange> sorted = new ArrayList<>(ranges);
        sorted.sort(Comparator.comparing(DateRange::start));
        long months = 0;
        DateRange current = null;
        for (DateRange r : sorted) {
            if (current == null) {
                current = r;
            } else if (!r.start().isAfter(current.end().plusMonths(1))) {
                current = new DateRange(current.start(), r.end().isAfter(current.end()) ? r.end() : current.end());
            } else {
                months += current.months();
                current = r;
            }
        }
        if (current != null) months += current.months();
        return months / 12.0;
    }

    /** Problems a model can make that annotations cannot catch, fed back into the repair loop. */
    public static List<String> checkExperienceDates(List<Experience> experiences, YearMonth now) {
        List<String> problems = new ArrayList<>();
        for (int i = 0; i < experiences.size(); i++) {
            Experience e = experiences.get(i);
            if (e.startDate() == null || e.endDate() == null
                    || !e.startDate().matches(DATE_REGEX) || !e.endDate().matches(END_DATE_REGEX)) {
                continue; // annotation validation already reports these
            }
            DateRange r = of(e, now);
            if (r.start().isAfter(now)) {
                problems.add("experiences[" + i + "]: startDate " + e.startDate() + " is in the future");
            } else if (r.start().isAfter(r.end())) {
                problems.add("experiences[" + i + "]: startDate " + e.startDate() + " is after endDate " + e.endDate());
            }
        }
        return problems;
    }
}
