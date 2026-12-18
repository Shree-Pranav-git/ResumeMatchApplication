package com.resumematch.tailor;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import tools.jackson.databind.json.JsonMapper;

import com.resumematch.ai.LlmClient;
import com.resumematch.ai.StructuredOutputService;
import com.resumematch.config.MatchProperties;
import com.resumematch.demo.HashingEmbeddingModel;
import com.resumematch.job.JobPosting;
import com.resumematch.job.Priority;
import com.resumematch.job.Requirement;
import com.resumematch.job.RequirementCategory;
import com.resumematch.matching.EvidenceIndex;
import com.resumematch.matching.MatchService;
import com.resumematch.resume.StoredResume;
import com.resumematch.skills.SkillMatcher;
import com.resumematch.skills.SkillNormalizer;

class TailorServiceTest {

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC);
    static final MatchProperties PROPS = new MatchProperties(3, 24, 0.10, 0.35, 0.90, 3);
    static final JsonMapper JSON = JsonMapper.builder().build();

    final SkillNormalizer normalizer = new SkillNormalizer();
    final HashingEmbeddingModel embeddings = new HashingEmbeddingModel(normalizer);
    final EvidenceIndex index = new EvidenceIndex(SimpleVectorStore.builder(embeddings).build());
    final MatchService matchService = new MatchService(normalizer, new SkillMatcher(embeddings, normalizer, PROPS), index, PROPS, CLOCK);

    final StoredResume stored = new StoredResume("r1", TailoringGuardTest.SOURCE, List.of(), Instant.now(), Instant.now());
    final JobPosting job = new JobPosting("Backend Engineer", "Northwind", List.of(
            new Requirement("PostgreSQL performance tuning", Priority.MUST_HAVE, RequirementCategory.SKILL, List.of("PostgreSQL"), null),
            new Requirement("Kubernetes", Priority.MUST_HAVE, RequirementCategory.SKILL, List.of("Kubernetes"), null)),
            List.of());

    static class Scripted implements LlmClient {
        final Deque<String> answers;
        int calls;

        Scripted(String... answers) {
            this.answers = new ArrayDeque<>(List.of(answers));
        }

        @Override
        public String complete(String systemPrompt, List<Turn> conversation) {
            calls++;
            return answers.size() > 1 ? answers.removeFirst() : answers.peekFirst();
        }
    }

    TailorService service(LlmClient llm) {
        index.index("r1", stored.resume());
        StructuredOutputService so = new StructuredOutputService(llm,
                Validation.buildDefaultValidatorFactory().getValidator(), PROPS);
        return new TailorService(matchService, so, new TailoringGuard(normalizer), normalizer, JSON, CLOCK);
    }

    static final TailoredResume CLEAN = TailoringGuardTest.tailored(null,
            "Backend engineer with 7 years of experience building Java and Spring Boot APIs.",
            List.of("Postgres", "Java", "Spring Boot", "JS"),
            List.of(new TailoredBullet("Cut p95 API latency from 480 ms to 120 ms with Redis caching and PostgreSQL indexes", TailoringGuardTest.B2),
                    new TailoredBullet("Built Java and Spring Boot REST APIs that process 1.2 million card payments per day", TailoringGuardTest.B1)));

    static final TailoredResume INVENTIVE = TailoringGuardTest.tailored(null, null, List.of("Kubernetes", "Java"),
            List.of(new TailoredBullet("Ran Java services on Kubernetes processing 1.2 million card payments per day", TailoringGuardTest.B1)));

    @Test
    void guardRejectionIsRepairedByTheModel() {
        Scripted llm = new Scripted(JSON.writeValueAsString(INVENTIVE), JSON.writeValueAsString(CLEAN));
        TailorResult r = service(llm).tailor(stored, job);

        assertThat(r.fallback()).isFalse();
        assertThat(r.attempts()).isEqualTo(2);
        assertThat(r.rejectedProblems().get(0)).contains("Kubernetes");
        assertThat(r.tailored().summary()).contains("7 years"); // 2019-07..2026-12 = 7.5 years, "7" is derived
        assertThat(r.changes()).anySatisfy(c -> {
            assertThat(c.original()).isEqualTo(TailoringGuardTest.B2);
            assertThat(c.reworded()).isTrue();
        });
        assertThat(r.education()).isEqualTo(TailoringGuardTest.SOURCE.education());
    }

    @Test
    void fallsBackToReorderingWhenTheModelKeepsInventing() {
        Scripted llm = new Scripted(JSON.writeValueAsString(INVENTIVE));
        TailorResult r = service(llm).tailor(stored, job);

        assertThat(llm.calls).isEqualTo(3);
        assertThat(r.fallback()).isTrue();
        assertThat(r.notes()).singleElement().asString().contains("only reorders");
        // Original text only, and the Postgres bullet (proves a must-have) moves to the top.
        assertThat(r.changes()).allSatisfy(c -> assertThat(c.reworded()).isFalse());
        assertThat(r.tailored().experiences().get(0).bullets().get(0).text()).isEqualTo(TailoringGuardTest.B2);
        assertThat(r.tailored().skills().get(0)).isEqualTo("Postgres");
        assertThat(r.tailored().skills()).doesNotContain("Kubernetes");
    }
}
