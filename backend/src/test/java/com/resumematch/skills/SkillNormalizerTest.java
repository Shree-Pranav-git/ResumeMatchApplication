package com.resumematch.skills;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class SkillNormalizerTest {

    final SkillNormalizer normalizer = new SkillNormalizer();

    @Test
    void aliasesMapToCanonicalNames() {
        assertThat(normalizer.canonicalize("JS")).isEqualTo("JavaScript");
        assertThat(normalizer.canonicalize("js")).isEqualTo("JavaScript");
        assertThat(normalizer.canonicalize("Postgres")).isEqualTo("PostgreSQL");
        assertThat(normalizer.canonicalize("node.js")).isEqualTo("Node.js");
        assertThat(normalizer.canonicalize("NodeJS")).isEqualTo("Node.js");
        assertThat(normalizer.canonicalize("k8s")).isEqualTo("Kubernetes");
        assertThat(normalizer.canonicalize("Spring-Boot")).isEqualTo("Spring Boot");
    }

    @Test
    void unknownSkillsAreTrimmedButKept() {
        assertThat(normalizer.canonicalize("  Snowflake   Data  ")).isEqualTo("Snowflake Data");
        assertThat(normalizer.isKnown("Snowflake")).isFalse();
    }

    @Test
    void canonicalizeAllRemovesDuplicates() {
        assertThat(normalizer.canonicalizeAll(List.of("JS", "JavaScript", "Javascript", "Java")))
                .containsExactly("JavaScript", "Java");
    }

    @Test
    void mentionsFindsAliasesInsideSentences() {
        assertThat(normalizer.mentions("Built a React dashboard in JS for managers", "JavaScript")).isTrue();
        assertThat(normalizer.mentions("Tuned queries in Postgres.", "PostgreSQL")).isTrue();
        assertThat(normalizer.mentions("Deployed to K8s clusters", "Kubernetes")).isTrue();
    }

    @Test
    void mentionsRespectsWordEdges() {
        assertThat(normalizer.mentions("Wrote JavaScript widgets", "Java")).isFalse();
        assertThat(normalizer.mentions("Wrote C++ libraries", "C")).isFalse();
        assertThat(normalizer.mentions("Wrote C++ libraries", "C++")).isTrue();
    }

    @Test
    void ambiguousShortAliasesAreCaseSensitive() {
        assertThat(normalizer.mentions("Services written in Go", "Go")).isTrue();
        assertThat(normalizer.mentions("Ready to go live", "Go")).isFalse();
        assertThat(normalizer.mentions("Designed REST endpoints", "REST APIs")).isTrue();
        assertThat(normalizer.mentions("Handled the rest of the migration", "REST APIs")).isFalse();
    }

    @Test
    void unknownSkillsAreStillMatchedLiterally() {
        assertThat(normalizer.mentions("Modelled data in Snowflake", "Snowflake")).isTrue();
    }

    @Test
    void findKnownSkillsListsCanonicalNames() {
        assertThat(normalizer.findKnownSkills("REST APIs in Java and Spring Boot on AWS"))
                .contains("REST APIs", "Java", "Spring Boot", "Amazon Web Services")
                .doesNotContain("JavaScript");
    }
}
