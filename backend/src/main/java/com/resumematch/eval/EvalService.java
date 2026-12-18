package com.resumematch.eval;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import tools.jackson.databind.json.JsonMapper;

import com.resumematch.config.MatchProperties;
import com.resumematch.job.Requirement;
import com.resumematch.matching.EvidenceIndex;
import com.resumematch.matching.MatchReport;
import com.resumematch.matching.MatchService;
import com.resumematch.matching.RequirementResult;
import com.resumematch.matching.RequirementScorer;
import com.resumematch.matching.Status;
import com.resumematch.skills.SkillMatcher;
import com.resumematch.skills.SkillNormalizer;
import com.resumematch.tailor.TailoredBullet;
import com.resumematch.tailor.TailoredExperience;
import com.resumematch.tailor.TailoredResume;
import com.resumematch.tailor.TailoringGuard;

/**
 * Measures how often the app agrees with human labels.
 *
 * <p>Matching: for every labelled requirement, compare our status (matched / partial / missing)
 * with the human one. Signals (skill checks, vector search, years) are collected once, then
 * re-scored for a grid of thresholds, so you can see which {@code semantic-low/high} values work
 * best for the embedding model you use, instead of guessing.
 *
 * <p>Guard: for every labelled rewrite, did the invention guard make the right call?
 *
 * <p>Runs on its own in-memory vector store and a fixed date (2026-12-01), so results are
 * repeatable and nothing touches the app's real data.
 */
public class EvalService {

    static final Clock EVAL_CLOCK = Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC);
    static final double[] LOWS = {0.05, 0.10, 0.15, 0.20, 0.25, 0.30, 0.35, 0.40};
    static final double[] WIDTHS = {0.15, 0.25, 0.35};

    private final EmbeddingModel embeddingModel;
    private final String embeddingName;
    private final SkillNormalizer normalizer;
    private final MatchProperties properties;
    private final JsonMapper json = JsonMapper.builder().build();

    public EvalService(EmbeddingModel embeddingModel, String embeddingName, SkillNormalizer normalizer, MatchProperties properties) {
        this.embeddingModel = embeddingModel;
        this.embeddingName = embeddingName;
        this.normalizer = normalizer;
        this.properties = properties;
    }

    public EvalReport run() {
        List<EvalCase> cases = loadCases();
        CachingEmbeddingModel embeddings = new CachingEmbeddingModel(embeddingModel);
        EvidenceIndex index = new EvidenceIndex(SimpleVectorStore.builder(embeddings).build());
        MatchService matcher = new MatchService(normalizer, new SkillMatcher(embeddings, normalizer, properties), index,
                properties, EVAL_CLOCK);

        Map<EvalCase, List<MatchService.Signals>> signals = new LinkedHashMap<>();
        for (EvalCase c : cases) {
            index.index(c.id(), c.resume());
            signals.put(c, matcher.collectSignals(c.id(), c.resume(), c.job()));
        }

        EvalReport.Scores current = score(signals, properties.semanticLow(), properties.semanticHigh());
        List<EvalReport.SweepPoint> sweep = new ArrayList<>();
        for (double low : LOWS) {
            for (double width : WIDTHS) {
                EvalReport.Scores s = score(signals, low, round2(low + width));
                sweep.add(new EvalReport.SweepPoint(low, round2(low + width), s.accuracy(), s.overclaims(), s.underclaims()));
            }
        }
        // Best = highest accuracy; ties go to fewer overclaims (false hope is worse than caution).
        EvalReport.SweepPoint best = sweep.stream()
                .max(Comparator.comparingDouble(EvalReport.SweepPoint::accuracy)
                        .thenComparing(p -> -p.overclaims())
                        .thenComparing(p -> -p.underclaims()))
                .orElseThrow();

        int requirements = cases.stream().mapToInt(c -> c.expected().size()).sum();
        return new EvalReport(Instant.now().toString(), embeddingName, cases.size(), requirements,
                embeddings.textsEmbedded(), current, sweep, best, evaluateGuard());
    }

    EvalReport.Scores score(Map<EvalCase, List<MatchService.Signals>> signals, double low, double high) {
        MatchProperties props = new MatchProperties(properties.maxAttempts(), properties.retentionHours(), low, high,
                properties.skillSimilarity(), properties.evidencePerRequirement());
        RequirementScorer scorer = new RequirementScorer(props);

        Map<String, Map<String, Integer>> confusion = new LinkedHashMap<>();
        for (Status e : Status.values()) {
            Map<String, Integer> row = new LinkedHashMap<>();
            for (Status a : Status.values()) row.put(a.name(), 0);
            confusion.put(e.name(), row);
        }
        int correct = 0, total = 0, overclaims = 0, underclaims = 0, evidenceChecks = 0, evidenceHits = 0, inRange = 0;
        List<EvalReport.CaseResult> perCase = new ArrayList<>();
        List<EvalReport.Miss> misses = new ArrayList<>();

        for (var entry : signals.entrySet()) {
            EvalCase c = entry.getKey();
            MatchReport report = MatchService.report(entry.getValue(), scorer, props);
            int caseCorrect = 0;
            for (EvalCase.Expected exp : c.expected()) {
                RequirementResult r = report.requirements().stream()
                        .filter(x -> x.requirement().text().equals(exp.requirement())).findFirst().orElseThrow();
                total++;
                confusion.get(exp.status().name()).merge(r.status().name(), 1, Integer::sum);
                if (r.status() == exp.status()) {
                    correct++;
                    caseCorrect++;
                } else {
                    misses.add(new EvalReport.Miss(c.id(), exp.requirement(), exp.status().name(), r.status().name(),
                            r.score(), r.explanation(), exp.note()));
                }
                if (r.status() == Status.MATCHED && exp.status() == Status.MISSING) overclaims++;
                if (r.status() == Status.MISSING && exp.status() == Status.MATCHED) underclaims++;
                if (exp.evidence() != null && exp.status() != Status.MISSING) {
                    evidenceChecks++;
                    String want = exp.evidence().toLowerCase(Locale.ROOT);
                    if (r.evidence().stream().anyMatch(e -> e.text().toLowerCase(Locale.ROOT).contains(want))) evidenceHits++;
                }
            }
            boolean ok = c.expectedScore().contains(report.score());
            if (ok) inRange++;
            perCase.add(new EvalReport.CaseResult(c.id(), report.score(), c.expectedScore().min(), c.expectedScore().max(),
                    ok, caseCorrect, c.expected().size()));
        }

        Map<String, EvalReport.PrecisionRecall> perStatus = new LinkedHashMap<>();
        for (Status s : Status.values()) {
            int tp = confusion.get(s.name()).get(s.name());
            int predicted = confusion.values().stream().mapToInt(row -> row.get(s.name())).sum();
            int actual = confusion.get(s.name()).values().stream().mapToInt(Integer::intValue).sum();
            perStatus.put(s.name(), new EvalReport.PrecisionRecall(ratio(tp, predicted), ratio(tp, actual), actual));
        }
        return new EvalReport.Scores(low, high, ratio(correct, total), correct, confusion, perStatus, overclaims, underclaims,
                ratio(evidenceHits, evidenceChecks), inRange, perCase, misses);
    }

    /**
     * Positive class = "invention" (should be blocked). Precision: of the rewrites the guard
     * blocked, how many really added something. Recall: of the real inventions, how many it caught.
     */
    EvalReport.GuardScores evaluateGuard() {
        GuardEvalSet set = read("eval/guard-cases.json", GuardEvalSet.class);
        TailoringGuard guard = new TailoringGuard(normalizer);
        var role = set.source().experiences().get(0);
        int tp = 0, fp = 0, fn = 0, tn = 0;
        List<EvalReport.GuardMiss> misses = new ArrayList<>();
        for (GuardEvalSet.Case gc : set.cases()) {
            TailoredResume t = new TailoredResume(null, null, List.of(), List.of(new TailoredExperience(
                    role.title(), role.company(), role.startDate(), role.endDate(),
                    List.of(new TailoredBullet(gc.tailored(), gc.sourceBullet())))));
            List<String> problems = guard.check(set.source(), t);
            boolean blocked = !problems.isEmpty();
            boolean invention = !gc.shouldPass();
            if (blocked && invention) tp++;
            else if (blocked) {
                fp++;
                misses.add(new EvalReport.GuardMiss(gc.tailored(), gc.why(), "false alarm", problems));
            } else if (invention) {
                fn++;
                misses.add(new EvalReport.GuardMiss(gc.tailored(), gc.why(), "missed invention", problems));
            } else tn++;
        }
        return new EvalReport.GuardScores(set.cases().size(), tp, fp, fn, tn, ratio(tp, tp + fp), ratio(tp, tp + fn),
                ratio(tp + tn, set.cases().size()), misses);
    }

    public List<EvalCase> loadCases() {
        try {
            Resource[] files = new PathMatchingResourcePatternResolver().getResources("classpath*:eval/cases/*.json");
            Arrays.sort(files, Comparator.comparing(Resource::getFilename));
            List<EvalCase> cases = new ArrayList<>();
            for (Resource f : files) {
                try (InputStream in = f.getInputStream()) {
                    EvalCase c = json.readValue(in, EvalCase.class);
                    validate(c);
                    cases.add(c);
                }
            }
            if (cases.isEmpty()) throw new IllegalStateException("No eval cases found under eval/cases/");
            return cases;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Every requirement must have exactly one label, so no case is silently half-scored. */
    static void validate(EvalCase c) {
        List<String> reqs = c.job().requirements().stream().map(Requirement::text).toList();
        List<String> labelled = c.expected().stream().map(EvalCase.Expected::requirement).toList();
        if (!(reqs.containsAll(labelled) && labelled.containsAll(reqs) && reqs.size() == labelled.size())) {
            throw new IllegalStateException("Eval case " + c.id() + ": labels do not match requirements one to one");
        }
    }

    private <T> T read(String path, Class<T> type) {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(path)) {
            return json.readValue(in, type);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static double ratio(int a, int b) {
        return b == 0 ? 0 : Math.round(1000.0 * a / b) / 1000.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
