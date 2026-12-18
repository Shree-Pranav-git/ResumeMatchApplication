package com.resumematch.resume;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * A resume as structured data. On purpose there are no name, email, phone or address fields:
 * matching does not need them, so we never ask the model for them and never store them.
 */
public record Resume(
        @JsonPropertyDescription("One-line professional summary or current title, if present, else null")
        String headline,

        @NotNull
        @JsonPropertyDescription("Every skill, tool, language or technology the resume names, as written")
        List<@NotBlank String> skills,

        @NotNull @Valid
        @JsonPropertyDescription("Work experience, most recent first")
        List<Experience> experiences,

        @NotNull @Valid
        List<Education> education) {
}
