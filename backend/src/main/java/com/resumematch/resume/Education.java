package com.resumematch.resume;

import jakarta.validation.constraints.NotBlank;

public record Education(
        @NotBlank String institution,
        String degree,
        String field,
        String graduationYear) {
}
