package com.resumematch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Tunable numbers for the app, bound from {@code resumematch.*} in application.yml.
 *
 * <p>The similarity thresholds depend on the embedding model: OpenAI's text-embedding-3-small
 * gives related sentences roughly 0.45-0.70 and unrelated ones roughly 0.10-0.30, so the defaults
 * sit in between. If you switch embedding model, re-tune these (that is what the evaluation set in
 * build step 5 is for).
 */
@ConfigurationProperties(prefix = "resumematch")
public record MatchProperties(
        Integer maxAttempts,
        Integer retentionHours,
        Double semanticLow,
        Double semanticHigh,
        Double skillSimilarity,
        Integer evidencePerRequirement) {

    public MatchProperties {
        if (maxAttempts == null) maxAttempts = 3;
        if (retentionHours == null) retentionHours = 24;
        if (semanticLow == null) semanticLow = 0.30;
        if (semanticHigh == null) semanticHigh = 0.55;
        if (skillSimilarity == null) skillSimilarity = 0.80;
        if (evidencePerRequirement == null) evidencePerRequirement = 3;
    }

    public static MatchProperties defaults() {
        return new MatchProperties(null, null, null, null, null, null);
    }
}
