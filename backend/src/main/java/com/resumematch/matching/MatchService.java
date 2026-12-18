package com.resumematch.matching;

import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.resumematch.config.MatchProperties;
import com.resumematch.job.JobPosting;
import com.resumematch.job.Priority;
import com.resumematch.job.Requirement;
import com.resumematch.job.RequirementCategory;
import com.resumematch.resume.DateRange;
import com.resumematch.resume.Experience;
import com.resumematch.resume.Resume;
import com.resumematch.skills.SkillMatcher;
import com.resumematch.skills.SkillNormalizer;

/**
 * Gathers the signals for every requirement (named skills, vector search, years) and hands them
 * to {@link RequirementScorer}. Then builds the overall score and the "highlight these" list.
 */
@Service
public class MatchService {

    private final SkillNormalizer normalizer;
    private final SkillMatcher skillMatcher;
    private final EvidenceIndex evidenceIndex;
    private final RequirementScorer scorer;
    private final MatchProperties properties;
    private final Clock clock;

    public MatchService(SkillNormalizer normalizer, SkillMatcher skillMatcher, EvidenceIndex evidenceIndex,
                        MatchProperties properties, Clock clock) {
        this.normalizer = normalizer;
        this.skillMatcher = skillMatcher;
        this.evidenceIndex = evidenceIndex;
        this.scorer = new RequirementScorer(properties);
        this.properties = properties;
        this.clock = clock;
    }

    /** Everything measured about one requirement before any scoring rule is applied. */
    public record Signals(Requirement requirement, List<SkillCheck> skillChecks, List<EvidenceIndex.Hit> hits, Double yearsFound) {
    }

    public MatchReport match(String resumeId, Resume resume, JobPosting job) {
        return report(collectSignals(resumeId, resume, job), scorer, properties);
    }

    /**
     * Step one of matching: look things up (named skills, vector search, years). This is the slow
     * part, because it calls the embedding model. The evaluation runs it once per case and then
     * re-scores the same signals under many threshold settings.
     */
    public List<Signals> collectSignals(String resumeId, Resume resume, JobPosting job) {
        List<Bullet> bullets = EvidenceIndex.bullets(resume);
        Set<String> resumeSkills = resumeSkills(resume, bullets);
        YearMonth now = YearMonth.now(clock);

        List<Signals> signals = new ArrayList<>();
        for (Requirement req : job.requirements()) {
            List<String> required = requiredSkills(req);
            List<SkillCheck> checks = required.stream().map(s -> checkSkill(s, bullets, resume, resumeSkills)).toList();
            List<EvidenceIndex.Hit> hits = evidenceIndex.search(resumeId, req.text(), properties.evidencePerRequirement());
            Double years = req.minYears() == null ? null : relevantYears(resume, required, now);
            signals.add(new Signals(req, checks, hits, years));
        }
        return signals;
    }

    /** Step two: apply the scoring rules. Pure and fast. */
    public static MatchReport report(List<Signals> signals, RequirementScorer scorer, MatchProperties properties) {
        List<RequirementResult> results = signals.stream()
                .map(sg -> scorer.score(sg.requirement(), sg.skillChecks(), sg.hits(), sg.yearsFound())).toList();

        int score = RequirementScorer.overall(results);
        long matched = results.stream().filter(r -> r.status() == Status.MATCHED).count();
        long partial = results.stream().filter(r -> r.status() == Status.PARTIAL).count();
        long missing = results.size() - matched - partial;
        List<String> missingMustHaves = results.stream()
                .filter(r -> r.status() == Status.MISSING && r.requirement().priority() == Priority.MUST_HAVE)
                .map(r -> r.requirement().text()).toList();
        List<String> missingSkills = results.stream()
                .filter(r -> r.requirement().priority() == Priority.MUST_HAVE)
                .flatMap(r -> r.skillChecks().stream())
                .filter(c -> c.kind() == SkillCheck.Kind.NONE)
                .map(SkillCheck::skill).distinct().toList();

        return new MatchReport(score, summary(score, missingMustHaves.size()), (int) matched, (int) partial, (int) missing,
                missingMustHaves, missingSkills, results, highlights(results),
                new MatchReport.ScoringRules(properties.semanticLow(), properties.semanticHigh(),
                        RequirementScorer.MUST_HAVE_WEIGHT, RequirementScorer.NICE_TO_HAVE_WEIGHT,
                        RequirementScorer.MATCHED_AT, RequirementScorer.PARTIAL_AT));
    }

    /** Skills named by the requirement, canonicalized; if the model listed none, look in the text. */
    List<String> requiredSkills(Requirement req) {
        List<String> skills = normalizer.canonicalizeAll(req.skills());
        if (skills.isEmpty() && req.category() == RequirementCategory.SKILL) {
            skills = List.copyOf(normalizer.findKnownSkills(req.text()));
        }
        return skills;
    }

    private Set<String> resumeSkills(Resume resume, List<Bullet> bullets) {
        Set<String> skills = new LinkedHashSet<>(normalizer.canonicalizeAll(resume.skills()));
        for (Bullet b : bullets) skills.addAll(normalizer.findKnownSkills(b.text()));
        return skills;
    }

    private SkillCheck checkSkill(String skill, List<Bullet> bullets, Resume resume, Set<String> resumeSkills) {
        for (Bullet b : bullets) {
            if (normalizer.mentions(b.text(), skill)) {
                return new SkillCheck(skill, SkillCheck.Kind.IN_BULLET, b.text(), b.source(), null);
            }
        }
        boolean listed = resume.skills().stream().anyMatch(s -> normalizer.canonicalize(s).equalsIgnoreCase(skill)
                || normalizer.mentions(s, skill));
        if (listed) {
            return new SkillCheck(skill, SkillCheck.Kind.IN_SKILLS_LIST, null, "Skills section", null);
        }
        Optional<SkillMatcher.RelatedSkill> related = skillMatcher.closest(skill, resumeSkills);
        if (related.isPresent()) {
            double sim = Math.round(related.get().similarity() * 100) / 100.0;
            return new SkillCheck(skill, SkillCheck.Kind.RELATED, related.get().resumeSkill(), null, sim);
        }
        return new SkillCheck(skill, SkillCheck.Kind.NONE, null, null, null);
    }

    /**
     * Years of experience relevant to the requirement. With named skills, only roles whose title or
     * bullets mention one of them count; otherwise all roles count. Overlapping roles count once.
     */
    double relevantYears(Resume resume, List<String> skills, YearMonth now) {
        List<DateRange> ranges = new ArrayList<>();
        for (Experience e : resume.experiences()) {
            boolean relevant = skills.isEmpty() || skills.stream().anyMatch(s ->
                    normalizer.mentions(e.title(), s) || e.bullets().stream().anyMatch(b -> normalizer.mentions(b, s)));
            if (relevant) ranges.add(DateRange.of(e, now));
        }
        return DateRange.totalYears(ranges);
    }

    /**
     * Bullets that back up the most (and most important) requirements. Each bullet earns
     * weight × requirement score × evidence strength for every requirement it supports.
     */
    static List<MatchReport.Highlight> highlights(List<RequirementResult> results) {
        Map<String, Double> value = new LinkedHashMap<>();
        Map<String, String> source = new LinkedHashMap<>();
        Map<String, List<String>> supports = new LinkedHashMap<>();
        for (RequirementResult r : results) {
            if (r.status() == Status.MISSING) continue;
            for (Evidence e : r.evidence()) {
                value.merge(e.text(), RequirementScorer.weight(r.requirement().priority()) * r.score() * e.strength(), Double::sum);
                source.putIfAbsent(e.text(), e.source());
                supports.computeIfAbsent(e.text(), k -> new ArrayList<>()).add(r.requirement().text());
            }
        }
        return value.entrySet().stream()
                .filter(e -> !"Skills section".equals(source.get(e.getKey())))
                .sorted(Map.Entry.<String, Double>comparingByValue(Comparator.reverseOrder()))
                .limit(5)
                .map(e -> new MatchReport.Highlight(e.getKey(), source.get(e.getKey()), supports.get(e.getKey())))
                .toList();
    }

    private static String summary(int score, int missingMustHaves) {
        String band = score >= 75 ? "Strong match" : score >= 50 ? "Partial match" : "Weak match";
        if (missingMustHaves == 0) return band + ": every must-have requirement has at least some evidence.";
        return band + ": " + missingMustHaves + " must-have requirement" + (missingMustHaves == 1 ? " has" : "s have")
                + " no evidence on your resume.";
    }
}
