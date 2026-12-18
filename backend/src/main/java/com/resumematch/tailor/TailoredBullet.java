package com.resumematch.tailor;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;

public record TailoredBullet(
        @NotBlank
        @JsonPropertyDescription("The reworded bullet")
        String text,

        @NotBlank
        @JsonPropertyDescription("The original bullet it was rewritten from, copied exactly")
        String sourceBullet) {
}
