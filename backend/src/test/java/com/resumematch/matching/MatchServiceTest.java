package com.resumematch.matching;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.SimpleVectorStore;

import com.resumematch.config.MatchProperties;
import com.resumematch.demo.HashingEmbeddingModel;
import com.resumematch.job.JobPosting;
import com.resumematch.job.Priority;
import com.resumematch.job.Requirement;
import com.resumematch.job.RequirementCategory;
import com.resumematch.resume.Education;
import com.resumematch.resume.Experience;
import com.resumematch.resume.Resume;
import com.resumematch.skills.SkillMatcher;
import com.resumematch.skills.SkillNormalizer;

/**
 * The whole matching pipeline (normalisation → vector store → scoring) with a local embedding
 * model and the in-memory vector store, so it runs without network or API key.
 */
class MatchServiceTest {

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC);
    static final MatchProperties PROPS = new MatchProperties(3, 24, 0.10, 0.35, 0.90, 3);

    final SkillNormalizer normalizer = new SkillNormalizer();
    final HashingEmbeddingModel embeddings = new HashingEmbeddingModel(normalizer);
    final EvidenceIndex index = new EvidenceIndex(SimpleVectorStore.builder(embeddings).build());
    final MatchService service = new MatchService(normalizer, new SkillMatcher(embeddings, normalizer, PROPS), index, PROPS, CLOCK);

    final Resume resume = new Resume("Backend engineer", List.of("Java", "Spring Boot", "JS", "Postgres"),
            List.of(
                    new Experience("Software Engineer", "Brightline", "2022-03", "present", List.of(
                            "Built REST APIs in Java and Spring Boot that process card payments",
                            "Added query indexes in Postgres to cut latency",
                            "Joined the on-call rotation and wrote runbooks for production incidents")),
                    new Experience("Junior Developer", "Cedar Health", "2019-07", "2022-02", List.of(
                            "Built a React dashboard in JS for clinic managers"))),
            List.of(new Education("University of Lakeside", "BSc", "Computer Science", "2019")));

    static Requirement req(String text, Priority p, RequirementCategory c, List<String> skills, Integer years) {
        return new Requirement(text, p, c, skills, years);
    }

    JobPosting job() {
        return new JobPosting("Backend Engineer", "Northwind", List.of(
                req("4+ years of Java", Priority.MUST_HAVE, RequirementCategory.EXPERIENCE, List.of("Java"), 4),
                req("Experience with PostgreSQL", Priority.MUST_HAVE, RequirementCategory.SKILL, List.of("PostgreSQL"), null),
                req("JavaScript for frontend work", Priority.NICE_TO_HAVE, RequirementCategory.SKILL, List.of("JavaScript"), null),
                req("Hands-on Kubernetes", Priority.MUST_HAVE, RequirementCategory.SKILL, List.of("Kubernetes"), null),
                req("Bachelor's degree in Computer Science", Priority.MUST_HAVE, RequirementCategory.EDUCATION, List.of(), null)),
                List.of());
    }

    @Test
    void producesExplainableReportForEachRequirement() {
        index.index("r1", resume);
        MatchReport report = service.match("r1", resume, job());

        RequirementResult java = report.requirements().get(0);
        assertThat(java.status()).isEqualTo(Status.MATCHED);
        assertThat(java.yearsFound()).isGreaterThanOrEqualTo(4.0);   // 2019-07..2026-12, Java in both roles
        assertThat(java.evidence()).isNotEmpty();

        RequirementResult postgres = report.requirements().get(1);    // resume says "Postgres"
        assertThat(postgres.status()).isEqualTo(Status.MATCHED);
        assertThat(postgres.evidence().get(0).text()).contains("Postgres");

        RequirementResult js = report.requirements().get(2);          // resume says "JS"
        assertThat(js.status()).isEqualTo(Status.MATCHED);
        assertThat(js.evidence().get(0).source()).isEqualTo("Junior Developer at Cedar Health");

        RequirementResult k8s = report.requirements().get(3);
        assertThat(k8s.status()).isEqualTo(Status.MISSING);
        assertThat(report.missingMustHaves()).containsExactly("Hands-on Kubernetes");
        assertThat(report.missingSkills()).containsExactly("Kubernetes");

        RequirementResult degree = report.requirements().get(4);      // found via indexed education line
        assertThat(degree.status()).isNotEqualTo(Status.MISSING);
        assertThat(degree.evidence()).anySatisfy(e -> assertThat(e.source()).isEqualTo("Education at University of Lakeside"));

        assertThat(report.score()).isBetween(50, 95);
        assertThat(report.highlights()).isNotEmpty();
        assertThat(report.summary()).contains("1 must-have requirement has no evidence");
    }

    @Test
    void searchOnlySeesTheGivenResumeAndDeleteRemovesVectors() {
        Resume other = new Resume(null, List.of("Kubernetes"), List.of(new Experience("SRE", "Other Co", "2020-01", "present",
                List.of("Ran Kubernetes clusters for 200 services"))), List.of());
        index.index("mine", resume);
        index.index("theirs", other);

        assertThat(index.search("mine", "Kubernetes clusters", 5))
                .noneSatisfy(h -> assertThat(h.bullet().company()).isEqualTo("Other Co"));

        index.delete("theirs");
        assertThat(index.search("theirs", "Kubernetes clusters", 5)).isEmpty();
        assertThat(index.search("mine", "Kubernetes clusters", 5)).isNotEmpty();
    }

    @Test
    void relevantYearsOnlyCountRolesMentioningTheSkill() {
        double reactYears = service.relevantYears(resume, List.of("React"), java.time.YearMonth.of(2026, 12));
        assertThat(reactYears).isEqualTo(32 / 12.0, org.assertj.core.data.Offset.offset(1e-9)); // 2019-07..2022-02
    }
}
