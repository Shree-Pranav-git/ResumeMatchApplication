package com.resumematch.matching;

import java.util.List;

/** The full answer shown on the page. */
public record MatchReport(
        int score,
        String summary,
        int matched,
        int partial,
        int missing,
        List<String> missingMustHaves,
        /** Skills named by must-have requirements that appear nowhere on the resume. */
        List<String> missingSkills,
        List<RequirementResult> requirements,
        List<Highlight> highlights,
        ScoringRules rules) {

    /** A resume bullet worth putting near the top, and the requirements it proves. */
    public record Highlight(String text, String source, List<String> supports) {
    }

    /** The numbers used, shown in the UI so the score is never a black box. */
    public record ScoringRules(double semanticLow, double semanticHigh, int mustHaveWeight, int niceToHaveWeight,
                               double matchedAt, double partialAt) {
    }
}
