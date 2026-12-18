package com.resumematch.matching;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import com.resumematch.config.MatchProperties;
import com.resumematch.job.Priority;
import com.resumematch.job.Requirement;

/**
 * Turns the raw signals for one requirement into a score from 0 to 1 and a plain-English reason.
 * No AI happens here: it is ordinary, testable Java, which is what makes the score explainable.
 *
 * <h2>How a requirement is scored</h2>
 * <ol>
 *   <li><b>Skill credit</b> (only if the requirement names skills): the average over its skills (or,
 *       for "any of" requirements like "React, Vue or Angular", the best one) of
 *       1.0 if a bullet names it, 0.75 if only the skills list does, 0.5 if a related skill is
 *       found by embeddings, 0 otherwise.</li>
 *   <li><b>Meaning credit</b>: the best embedding similarity between the requirement and any
 *       bullet, mapped onto 0..1. At or below {@code semanticLow} it is 0, at or above
 *       {@code semanticHigh} it is 1, linear in between. With low=0.30 and high=0.55 a similarity
 *       of 0.45 gives 0.6.</li>
 *   <li><b>Combine</b>: without named skills the score is the meaning credit. With named skills it
 *       is {@code max(skillCredit, min(meaningCredit, 0.6))}: a bullet that sounds similar can earn
 *       at most a partial match, because "5 years of Kotlin" should not fully satisfy "Java".</li>
 *   <li><b>Years</b>: if the requirement asks for N years and the relevant experience adds up to
 *       fewer, the score is multiplied by found/N (3 of 5 years → ×0.6).</li>
 *   <li><b>Status</b>: ≥ 0.75 matched, ≥ 0.40 partial, otherwise missing.</li>
 * </ol>
 */
public class RequirementScorer {

    public static final double MATCHED_AT = 0.75;
    public static final double PARTIAL_AT = 0.40;
    static final double SEMANTIC_ONLY_CAP_WITH_SKILLS = 0.6;
    public static final int MUST_HAVE_WEIGHT = 3;
    public static final int NICE_TO_HAVE_WEIGHT = 1;

    private final double low;
    private final double high;
    private final int maxEvidence;

    public RequirementScorer(MatchProperties properties) {
        this.low = properties.semanticLow();
        this.high = properties.semanticHigh();
        this.maxEvidence = properties.evidencePerRequirement();
    }

    public RequirementResult score(Requirement req, List<SkillCheck> skillChecks,
                                   List<EvidenceIndex.Hit> hits, Double yearsFound) {
        List<String> reasons = new ArrayList<>();

        Double skillCredit = null;
        if (!skillChecks.isEmpty()) {
            boolean anyOf = Boolean.TRUE.equals(req.anyOf()) && skillChecks.size() > 1;
            skillCredit = anyOf
                    ? skillChecks.stream().mapToDouble(c -> c.kind().credit).max().orElse(0)
                    : skillChecks.stream().mapToDouble(c -> c.kind().credit).average().orElse(0);
            reasons.add(describeSkills(skillChecks) + (anyOf ? " Any one of these is enough." : ""));
        }

        double best = hits.stream().mapToDouble(EvidenceIndex.Hit::similarity).max().orElse(0);
        double meaningCredit = meaningCredit(best);
        if (!hits.isEmpty()) {
            reasons.add("Closest bullet has similarity %.2f (strong match from %.2f, none at %.2f or below)."
                    .formatted(best, high, low));
        }

        double score;
        if (skillCredit == null) {
            score = meaningCredit;
        } else {
            score = Math.max(skillCredit, Math.min(meaningCredit, SEMANTIC_ONLY_CAP_WITH_SKILLS));
            if (meaningCredit > skillCredit && meaningCredit >= PARTIAL_AT && skillCredit < SEMANTIC_ONLY_CAP_WITH_SKILLS) {
                reasons.add("Some of your experience is similar in meaning, but because the named skill is not on your resume it counts as a partial match at most.");
            }
        }

        if (req.minYears() != null && req.minYears() > 0 && yearsFound != null) {
            if (yearsFound + 1e-9 < req.minYears()) {
                double factor = yearsFound / req.minYears();
                score = Math.min(score * factor, MATCHED_AT - 0.01);
                reasons.add(("Needs %d+ years; your relevant roles cover %.1f, so the score is scaled to %d%% "
                        + "and, as the stated minimum is not met, it can be partial at most.")
                        .formatted(req.minYears(), yearsFound, Math.round(factor * 100)));
            } else {
                reasons.add("Needs %d+ years; your relevant roles cover %.1f.".formatted(req.minYears(), yearsFound));
            }
        }

        score = round2(clamp(score));
        Status status = score >= MATCHED_AT ? Status.MATCHED : score >= PARTIAL_AT ? Status.PARTIAL : Status.MISSING;
        if (status == Status.MISSING && reasons.isEmpty()) {
            reasons.add("Nothing on your resume relates to this requirement.");
        }

        return new RequirementResult(req, status, score, skillChecks, hits.isEmpty() ? null : round2(best),
                yearsFound == null ? null : round2(yearsFound), evidence(skillChecks, hits), String.join(" ", reasons));
    }

    double meaningCredit(double similarity) {
        if (similarity <= low) return 0;
        if (similarity >= high) return 1;
        return (similarity - low) / (high - low);
    }

    /** Similar-meaning bullets weaker than this are not shown as evidence (they add noise, not proof). */
    static final double MIN_EVIDENCE_STRENGTH = 0.2;

    /** Bullets that name a required skill come first; then bullets that are close in meaning. */
    private List<Evidence> evidence(List<SkillCheck> skillChecks, List<EvidenceIndex.Hit> hits) {
        Map<String, Evidence> byText = new LinkedHashMap<>();
        Map<String, Double> simByText = hits.stream()
                .collect(Collectors.toMap(h -> h.bullet().text(), h -> round2(h.similarity()), Math::max));
        Map<String, String> sourceByText = hits.stream()
                .collect(Collectors.toMap(h -> h.bullet().text(), h -> h.bullet().source(), (a, b) -> a));

        for (SkillCheck c : skillChecks) {
            if (c.kind() == SkillCheck.Kind.IN_BULLET && c.detail() != null) {
                byText.merge(c.detail(),
                        new Evidence(c.detail(), c.source() != null ? c.source() : sourceByText.get(c.detail()), "names " + c.skill(), simByText.get(c.detail()), 1.0),
                        (a, b) -> new Evidence(a.text(), a.source(), a.reason() + ", " + c.skill(), a.similarity(), 1.0));
            }
        }
        for (EvidenceIndex.Hit h : hits) {
            double strength = round2(meaningCredit(h.similarity()));
            if (strength >= MIN_EVIDENCE_STRENGTH && !byText.containsKey(h.bullet().text())) {
                byText.put(h.bullet().text(), new Evidence(h.bullet().text(), h.bullet().source(), "similar meaning",
                        round2(h.similarity()), strength));
            }
        }
        return byText.values().stream().limit(maxEvidence).toList();
    }

    private static String describeSkills(List<SkillCheck> checks) {
        List<String> parts = new ArrayList<>();
        for (SkillCheck c : checks) {
            parts.add(switch (c.kind()) {
                case IN_BULLET -> c.skill() + ": shown in your experience";
                case IN_SKILLS_LIST -> c.skill() + ": only in your skills list";
                case RELATED -> c.skill() + ": not named, closest is " + c.detail()
                        + String.format(Locale.ROOT, " (similarity %.2f)", c.similarity());
                case NONE -> c.skill() + ": not found";
            });
        }
        return String.join("; ", parts) + ".";
    }

    public static int weight(Priority p) {
        return p == Priority.MUST_HAVE ? MUST_HAVE_WEIGHT : NICE_TO_HAVE_WEIGHT;
    }

    /**
     * Overall score out of 100: a weighted average where must-haves count 3× nice-to-haves.
     * Example: must-haves scoring 1.0 and 0.5, one nice-to-have scoring 0 →
     * (3·1.0 + 3·0.5 + 1·0) / (3+3+1) = 0.64 → 64.
     */
    public static int overall(List<RequirementResult> results) {
        double num = 0, den = 0;
        for (RequirementResult r : results) {
            int w = weight(r.requirement().priority());
            num += w * r.score();
            den += w;
        }
        return den == 0 ? 0 : (int) Math.round(100 * num / den);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
