package com.resumematch.job;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * One thing the job asks for. Example: "5+ years of Java with Spring Boot (required)" becomes
 * {@code text="5+ years of Java with Spring Boot", priority=MUST_HAVE, category=SKILL,
 * skills=["Java","Spring Boot"], minYears=5, anyOf=false}. "Airflow or Dagster" has anyOf=true:
 * either skill on its own satisfies it.
 */
public record Requirement(
        @NotBlank
        @JsonPropertyDescription("The requirement in the posting's own words, one requirement only")
        String text,

        @NotNull
        @JsonPropertyDescription("MUST_HAVE if required/essential; NICE_TO_HAVE if preferred, bonus or 'a plus'")
        Priority priority,

        @NotNull
        RequirementCategory category,

        @NotNull
        @JsonPropertyDescription("Specific technologies, tools or skills named in this requirement; empty if none")
        List<@NotBlank String> skills,

        @Min(0) @Max(40)
        @JsonPropertyDescription("Minimum years of experience if the requirement states a number, else null")
        Integer minYears,

        @JsonPropertyDescription("true when any ONE of the listed skills is enough, e.g. 'React, Vue or Angular'; "
                + "false when all are needed, e.g. 'Docker and Kubernetes'")
        Boolean anyOf) {

    public Requirement {
        anyOf = Boolean.TRUE.equals(anyOf);
    }

    /** For requirements where every listed skill is needed. */
    public Requirement(String text, Priority priority, RequirementCategory category, List<String> skills, Integer minYears) {
        this(text, priority, category, skills, minYears, false);
    }
}
