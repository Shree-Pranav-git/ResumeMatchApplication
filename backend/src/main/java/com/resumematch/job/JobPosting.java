package com.resumematch.job;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record JobPosting(
        @JsonPropertyDescription("Job title, or null if not stated")
        String title,

        @JsonPropertyDescription("Hiring company, or null if not stated")
        String company,

        @NotEmpty @Valid
        @JsonPropertyDescription("Each distinct requirement or qualification the candidate must or should have")
        List<Requirement> requirements,

        @NotNull
        @JsonPropertyDescription("What the person will do in the role, one short item each")
        List<String> responsibilities) {
}
