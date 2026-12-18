package com.resumematch.matching;

import java.util.List;

import com.resumematch.job.Requirement;

/** The verdict for one requirement, with everything needed to explain it. */
public record RequirementResult(
        Requirement requirement,
        Status status,
        double score,
        List<SkillCheck> skillChecks,
        Double bestSimilarity,
        Double yearsFound,
        List<Evidence> evidence,
        String explanation) {
}
