package com.resumematch.ai;

import java.util.List;

/**
 * A parsed, validated value plus how hard it was to get: {@code attempts} is 1 when the first
 * answer was valid, and {@code repairedProblems} lists what was wrong with the rejected answers.
 */
public record StructuredResult<T>(T value, int attempts, List<String> repairedProblems) {
}
