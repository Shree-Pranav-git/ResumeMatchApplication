package com.resumematch.tailor;

import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import com.resumematch.ai.StructuredOutputException;
import com.resumematch.ai.StructuredOutputService;
import com.resumematch.ai.StructuredResult;
import com.resumematch.job.JobPosting;
import com.resumematch.job.Priority;
import com.resumematch.matching.Evidence;
import com.resumematch.matching.MatchReport;
import com.resumematch.matching.MatchService;
import com.resumematch.matching.RequirementResult;
import com.resumematch.matching.RequirementScorer;
import com.resumematch.resume.DateRange;
import com.resumematch.resume.Experience;
import com.resumematch.resume.Resume;
import com.resumematch.resume.StoredResume;
import com.resumematch.skills.SkillNormalizer;

/**
 * Builds a version of the resume aimed at one job:
 * <ol>
 *   <li>Runs the match, so we know which bullets prove which requirements.</li>
 *   <li>Asks the model to reword and reorder, giving it the resume, the requirements and the
 *       bullets ranked by relevance.</li>
 *   <li>Checks the answer with {@link TailoringGuard} inside the same validate-and-repair loop as
 *       parsing: each rejected answer goes back to the model with the guard's exact complaints.</li>
 *   <li>If no answer passes, falls back to a version made without AI: original bullets, most
 *       relevant first. The user always gets something truthful.</li>
 * </ol>
 */
@Service
public class TailorService {

    private static final Logger log = LoggerFactory.getLogger(TailorService.class);

    static final String INSTRUCTIONS = """
            You tailor a resume to a job posting. You may only REWORD and REORDER what is already in the resume.
            Rules:
            - Keep every role's company, title, startDate and endDate exactly as in the resume. Do not add roles.
            - Each bullet must be rewritten from exactly one original bullet; put that original, copied exactly, in sourceBullet.
            - Put the bullets that best prove the job's requirements first. You may leave out bullets that are irrelevant.
            - Use the job's wording for a skill only when the resume shows that same skill (e.g. "JS" may become "JavaScript").
            - Never add a skill, tool, number, percentage, company, client, product or responsibility that is not in the original bullet.
            - Never claim a requirement the resume does not show. Missing requirements stay missing.
            - Keep each bullet about the same length as its original.
            - skills: only skills from the resume, most relevant to the job first.
            - summary: 2-3 sentences built only from facts in the resume, or null.""";

    private final MatchService matchService;
    private final StructuredOutputService structuredOutput;
    private final TailoringGuard guard;
    private final SkillNormalizer normalizer;
    private final JsonMapper json;
    private final Clock clock;

    public TailorService(MatchService matchService, StructuredOutputService structuredOutput, TailoringGuard guard,
                         SkillNormalizer normalizer, JsonMapper json, Clock clock) {
        this.matchService = matchService;
        this.structuredOutput = structuredOutput;
        this.guard = guard;
        this.normalizer = normalizer;
        this.json = json;
        this.clock = clock;
    }

    public TailorResult tailor(StoredResume stored, JobPosting job) {
        Resume resume = stored.resume();
        MatchReport report = matchService.match(stored.id(), resume, job);
        Map<String, Double> relevance = bulletRelevance(report);
        Set<String> derived = derivedNumbers(resume);

        String input = json.writeValueAsString(Map.of(
                "job", Map.of(
                        "title", String.valueOf(job.title()),
                        "mustHave", job.requirements().stream().filter(r -> r.priority() == Priority.MUST_HAVE).map(r -> r.text()).toList(),
                        "niceToHave", job.requirements().stream().filter(r -> r.priority() == Priority.NICE_TO_HAVE).map(r -> r.text()).toList()),
                "resume", resume,
                "bulletsMostRelevantFirst", rankedBullets(resume, relevance),
                "requirementsNotShownOnResume", report.missingMustHaves()));

        try {
            StructuredResult<TailoredResume> r = structuredOutput.extract(INSTRUCTIONS, input, TailoredResume.class,
                    t -> guard.check(resume, t, derived));
            return result(resume, r.value(), r.attempts(), r.repairedProblems(), false, List.of());
        } catch (StructuredOutputException e) {
            log.warn("Tailoring rejected on every attempt, using reorder-only fallback: {}", e.problemsPerAttempt());
            TailoredResume reordered = reorderOnly(resume, relevance, job);
            List<String> stillBad = guard.check(resume, reordered, derived);
            if (!stillBad.isEmpty()) throw new IllegalStateException("Fallback failed the guard: " + stillBad);
            return result(resume, reordered, e.problemsPerAttempt().size(), e.problemsPerAttempt(), true, List.of(
                    "The AI's rewrites kept adding things that are not on your resume, so this version only reorders "
                            + "your original bullets and skills, most relevant first."));
        }
    }

    /** Re-checks a tailored resume (e.g. one sent back for export) against the original. */
    public List<String> verify(Resume resume, TailoredResume tailored) {
        return guard.check(resume, tailored, derivedNumbers(resume));
    }

    /** How much each bullet helps: weight × requirement score × evidence strength, summed. */
    static Map<String, Double> bulletRelevance(MatchReport report) {
        Map<String, Double> relevance = new HashMap<>();
        for (RequirementResult r : report.requirements()) {
            for (Evidence e : r.evidence()) {
                relevance.merge(e.text(), RequirementScorer.weight(r.requirement().priority()) * r.score() * e.strength(), Double::sum);
            }
        }
        return relevance;
    }

    private static List<String> rankedBullets(Resume resume, Map<String, Double> relevance) {
        return resume.experiences().stream().flatMap(e -> e.bullets().stream())
                .sorted(Comparator.comparingDouble((String b) -> relevance.getOrDefault(b, 0.0)).reversed())
                .toList();
    }

    /** No-AI version: same roles, original bullets sorted by relevance, job's skills first. */
    TailoredResume reorderOnly(Resume resume, Map<String, Double> relevance, JobPosting job) {
        List<TailoredExperience> exps = new ArrayList<>();
        for (Experience e : resume.experiences()) {
            List<TailoredBullet> bullets = e.bullets().stream()
                    .sorted(Comparator.comparingDouble((String b) -> relevance.getOrDefault(b, 0.0)).reversed())
                    .map(b -> new TailoredBullet(b, b)).toList();
            exps.add(new TailoredExperience(e.title(), e.company(), e.startDate(), e.endDate(), bullets));
        }
        List<String> wanted = job.requirements().stream().flatMap(r -> r.skills().stream()).map(normalizer::canonicalize).toList();
        List<String> skills = resume.skills().stream()
                .sorted(Comparator.comparingInt((String s) -> wanted.contains(normalizer.canonicalize(s)) ? 0 : 1))
                .toList();
        return new TailoredResume(resume.headline(), null, skills, exps);
    }

    /** Whole and rounded years of experience, so a summary may say "7 years" for 7.5. */
    private Set<String> derivedNumbers(Resume resume) {
        YearMonth now = YearMonth.now(clock);
        double years = DateRange.totalYears(resume.experiences().stream().map(e -> DateRange.of(e, now)).toList());
        return Set.of(String.valueOf((int) Math.floor(years)), String.valueOf(Math.round(years)));
    }

    private static TailorResult result(Resume resume, TailoredResume t, int attempts, List<String> problems,
                                       boolean fallback, List<String> notes) {
        Map<String, String> originalBySquash = new LinkedHashMap<>();
        resume.experiences().forEach(e -> e.bullets().forEach(b -> originalBySquash.put(b.trim().toLowerCase(), b)));
        List<TailorResult.Change> changes = new ArrayList<>();
        for (TailoredExperience e : t.experiences()) {
            for (TailoredBullet b : e.bullets()) {
                String original = originalBySquash.getOrDefault(b.sourceBullet().trim().toLowerCase(), b.sourceBullet());
                changes.add(new TailorResult.Change(e.company(), original, b.text(), !original.trim().equals(b.text().trim())));
            }
        }
        return new TailorResult(t, resume.education(), changes, attempts, problems, fallback, notes);
    }
}
