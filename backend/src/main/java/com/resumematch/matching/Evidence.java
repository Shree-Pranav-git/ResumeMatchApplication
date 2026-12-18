package com.resumematch.matching;

/**
 * A resume line that supports a requirement, and why it was picked. {@code strength} is 1.0 when
 * the line names a required skill, otherwise the meaning credit of its similarity (0..1).
 */
public record Evidence(String text, String source, String reason, Double similarity, double strength) {
}
