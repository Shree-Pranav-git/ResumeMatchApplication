package com.resumematch.tailor;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record TailoredExperience(
        @NotBlank String title,
        @NotBlank String company,
        @NotBlank String startDate,
        @NotBlank String endDate,

        @NotNull @Valid
        @JsonPropertyDescription("Bullets for this role, most relevant first; each rewritten from exactly one original bullet")
        List<TailoredBullet> bullets) {
}
