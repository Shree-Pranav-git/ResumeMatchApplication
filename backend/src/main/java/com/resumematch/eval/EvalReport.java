package com.resumematch.eval;

import java.util.List;
import java.util.Map;

/** Everything one evaluation run measured. Written to eval-reports/ as JSON and Markdown. */
public record EvalReport(
        String runAt,
        String embeddingModel,
        int cases,
        int requirements,
        int textsEmbedded,
        Scores current,
        List<SweepPoint> sweep,
        SweepPoint best,
        GuardScores guard) {

    /** Results for one threshold setting. */
    public record Scores(
            double semanticLow,
            double semanticHigh,
            double accuracy,
            int correct,
            /** expected status → predicted status → count */
            Map<String, Map<String, Integer>> confusion,
            Map<String, PrecisionRecall> perStatus,
            /** predicted MATCHED where a human says MISSING: the costliest mistake (false hope) */
            int overclaims,
            /** predicted MISSING where a human says MATCHED: real experience not recognised */
            int underclaims,
            double evidenceHitRate,
            int scoresInRange,
            List<CaseResult> perCase,
            List<Miss> misses) {
    }

    public record PrecisionRecall(double precision, double recall, int support) {
    }

    public record CaseResult(String id, int score, int expectedMin, int expectedMax, boolean inRange, int correct, int total) {
    }

    public record Miss(String caseId, String requirement, String expected, String actual, double score,
                       String explanation, String note) {
    }

    public record SweepPoint(double semanticLow, double semanticHigh, double accuracy, int overclaims, int underclaims) {
    }

    public record GuardScores(int cases, int truePositives, int falsePositives, int falseNegatives, int trueNegatives,
                              double precision, double recall, double accuracy, List<GuardMiss> misses) {
    }

    /** @param kind "missed invention" (let through) or "false alarm" (blocked a faithful rewrite) */
    public record GuardMiss(String tailored, String why, String kind, List<String> guardSaid) {
    }
}
