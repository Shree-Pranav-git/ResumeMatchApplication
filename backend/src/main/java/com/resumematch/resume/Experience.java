package com.resumematch.resume;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** One job or project on the resume. Dates are "YYYY-MM" (or "YYYY"), end date may be "present". */
public record Experience(
        @NotBlank String title,
        @NotBlank String company,

        @NotNull
        @Pattern(regexp = DateRange.DATE_REGEX, message = "must be YYYY-MM or YYYY")
        @JsonPropertyDescription("Start date as YYYY-MM, or YYYY if only the year is given")
        String startDate,

        @NotNull
        @Pattern(regexp = DateRange.END_DATE_REGEX, message = "must be YYYY-MM, YYYY or present")
        @JsonPropertyDescription("End date as YYYY-MM, YYYY, or the word present")
        String endDate,

        @NotNull
        @JsonPropertyDescription("The bullet points copied word for word from the resume")
        List<@NotBlank String> bullets) {
}
