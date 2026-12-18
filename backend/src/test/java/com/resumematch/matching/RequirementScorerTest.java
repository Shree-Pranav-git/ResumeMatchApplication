package com.resumematch.matching;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.resumematch.config.MatchProperties;
import com.resumematch.job.Priority;
import com.resumematch.job.Requirement;
import com.resumematch.job.RequirementCategory;

class RequirementScorerTest {

    // Defaults: semanticLow 0.30, semanticHigh 0.55
    final RequirementScorer scorer = new RequirementScorer(MatchProperties.defaults());

    static Requirement req(String text, Priority p, List<String> skills, Integer years) {
        return new Requirement(text, p, RequirementCategory.SKILL, skills, years);
    }

    static EvidenceIndex.Hit hit(String text, double sim) {
        return new EvidenceIndex.Hit(new Bullet(text, "Acme", "Engineer", 0), sim);
    }

    static SkillCheck inBullet(String skill, String bullet) {
        return new SkillCheck(skill, SkillCheck.Kind.IN_BULLET, bullet, "Engineer at Acme", null);
    }

    @Test
    void skillShownInABulletIsMatchedWithThatBulletAsEvidence() {
        String bullet = "Built REST APIs in Java and Spring Boot";
        RequirementResult r = scorer.score(req("Strong Spring Boot", Priority.MUST_HAVE, List.of("Spring Boot"), null),
                List.of(inBullet("Spring Boot", bullet)), List.of(hit(bullet, 0.62)), null);

        assertThat(r.status()).isEqualTo(Status.MATCHED);
        assertThat(r.score()).isEqualTo(1.0);
        assertThat(r.evidence()).first().satisfies(e -> {
            assertThat(e.text()).isEqualTo(bullet);
            assertThat(e.reason()).isEqualTo("names Spring Boot");
            assertThat(e.source()).isEqualTo("Engineer at Acme");
        });
        assertThat(r.explanation()).contains("Spring Boot: shown in your experience");
    }

    @Test
    void halfTheNamedSkillsGivesAPartialMatch() {
        RequirementResult r = scorer.score(req("Docker and Kubernetes", Priority.MUST_HAVE, List.of("Docker", "Kubernetes"), null),
                List.of(inBullet("Docker", "Packaged services in Docker"),
                        new SkillCheck("Kubernetes", SkillCheck.Kind.NONE, null, null, null)),
                List.of(hit("Packaged services in Docker", 0.40)), null);

        assertThat(r.score()).isEqualTo(0.5);
        assertThat(r.status()).isEqualTo(Status.PARTIAL);
        assertThat(r.explanation()).contains("Kubernetes: not found");
    }

    @Test
    void meaningCreditIsLinearBetweenTheBands() {
        assertThat(scorer.meaningCredit(0.30)).isEqualTo(0.0);
        assertThat(scorer.meaningCredit(0.45)).isCloseTo(0.6, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(scorer.meaningCredit(0.70)).isEqualTo(1.0);
    }

    @Test
    void requirementWithoutNamedSkillsIsScoredByMeaning() {
        RequirementResult r = scorer.score(req("Own production reliability and on-call", Priority.MUST_HAVE, List.of(), null),
                List.of(), List.of(hit("Joined the on-call rotation and wrote runbooks", 0.58)), null);
        assertThat(r.status()).isEqualTo(Status.MATCHED);
        assertThat(r.evidence()).first().satisfies(e -> assertThat(e.reason()).isEqualTo("similar meaning"));
    }

    @Test
    void similarSoundingBulletCannotFullyMatchAMissingNamedSkill() {
        RequirementResult r = scorer.score(req("Kafka", Priority.NICE_TO_HAVE, List.of("Apache Kafka"), null),
                List.of(new SkillCheck("Apache Kafka", SkillCheck.Kind.NONE, null, null, null)),
                List.of(hit("Built event pipelines with RabbitMQ", 0.70)), null);

        assertThat(r.score()).isEqualTo(0.6);
        assertThat(r.status()).isEqualTo(Status.PARTIAL);
        assertThat(r.explanation()).contains("partial match at most");
    }

    @Test
    void tooFewYearsScalesTheScoreDown() {
        RequirementResult r = scorer.score(req("5+ years Java", Priority.MUST_HAVE, List.of("Java"), 5),
                List.of(inBullet("Java", "Built APIs in Java")), List.of(hit("Built APIs in Java", 0.6)), 3.0);

        assertThat(r.score()).isEqualTo(0.6);
        assertThat(r.status()).isEqualTo(Status.PARTIAL);
        assertThat(r.yearsFound()).isEqualTo(3.0);
        assertThat(r.explanation()).contains("Needs 5+ years").contains("3.0").contains("60%");
    }

    @Test
    void anyOfRequirementNeedsOnlyOneSkill() {
        Requirement anyOf = new Requirement("React, Vue or Angular", Priority.MUST_HAVE, RequirementCategory.SKILL,
                List.of("React", "Vue", "Angular"), null, true);
        List<SkillCheck> checks = List.of(inBullet("React", "Built a React dashboard"),
                new SkillCheck("Vue", SkillCheck.Kind.NONE, null, null, null),
                new SkillCheck("Angular", SkillCheck.Kind.NONE, null, null, null));
        RequirementResult r = scorer.score(anyOf, checks, List.of(), null);
        assertThat(r.status()).isEqualTo(Status.MATCHED);
        assertThat(r.explanation()).contains("Any one of these is enough");

        Requirement allOf = new Requirement("React, Vue and Angular", Priority.MUST_HAVE, RequirementCategory.SKILL,
                List.of("React", "Vue", "Angular"), null, false);
        assertThat(scorer.score(allOf, checks, List.of(), null).score()).isEqualTo(0.33);
    }

    @Test
    void nearMissOnYearsIsStillOnlyPartial() {
        // 3.5 of 4 years would scale 1.0 to 0.875, but a stated minimum that is not met caps at partial.
        RequirementResult r = scorer.score(req("4+ years Python", Priority.MUST_HAVE, List.of("Python"), 4),
                List.of(inBullet("Python", "Built APIs in Python")), List.of(), 3.5);
        assertThat(r.status()).isEqualTo(Status.PARTIAL);
        assertThat(r.score()).isEqualTo(0.74);
        assertThat(r.explanation()).contains("partial at most");
    }

    @Test
    void nothingRelevantIsMissing() {
        RequirementResult r = scorer.score(req("AWS certification", Priority.NICE_TO_HAVE, List.of(), null),
                List.of(), List.of(hit("Built a React dashboard", 0.12)), null);
        assertThat(r.status()).isEqualTo(Status.MISSING);
        assertThat(r.evidence()).isEmpty(); // weak hits are never shown as evidence
        assertThat(r.explanation()).doesNotContain("partial match at most");
    }

    @Test
    void overallScoreWeightsMustHavesThreeTimes() {
        RequirementResult must1 = scored(Priority.MUST_HAVE, 1.0);
        RequirementResult must2 = scored(Priority.MUST_HAVE, 0.5);
        RequirementResult nice = scored(Priority.NICE_TO_HAVE, 0.0);
        // (3*1.0 + 3*0.5 + 1*0) / 7 = 0.643 → 64
        assertThat(RequirementScorer.overall(List.of(must1, must2, nice))).isEqualTo(64);
        assertThat(RequirementScorer.overall(List.of())).isZero();
    }

    static RequirementResult scored(Priority p, double score) {
        return new RequirementResult(req("x", p, List.of(), null), Status.MATCHED, score, List.of(), null, null, List.of(), "");
    }
}
