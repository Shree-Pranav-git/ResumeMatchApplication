package com.resumematch.tailor;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * A resume reworded and reordered for one job. Every bullet carries the original bullet it was
 * written from ({@code sourceBullet}), so the guard can compare the two word by word.
 */
public record TailoredResume(
        @JsonPropertyDescription("Headline for this job, using only titles and skills from the resume, or null")
        String headline,

        @JsonPropertyDescription("2-3 sentence summary using only facts from the resume, or null")
        String summary,

        @NotNull
        @JsonPropertyDescription("Skills from the resume, most relevant to the job first. Never add a skill.")
        List<String> skills,

        @NotNull @Valid
        @JsonPropertyDescription("The same roles as the resume, with company, title and dates copied unchanged")
        List<TailoredExperience> experiences) {
}
