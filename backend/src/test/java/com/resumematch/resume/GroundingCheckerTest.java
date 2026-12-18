package com.resumematch.resume;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class GroundingCheckerTest {

    static final String SOURCE = """
            SKILLS: Java, Spring Boot, Postgres
            Software Engineer - Acme
            - Built REST APIs in Spring Boot used by 40,000 customers
            - Migrated nightly jobs to Spring Batch""";

    final GroundingChecker checker = new GroundingChecker();

    Resume resumeWith(List<String> skills, List<String> bullets) {
        return new Resume("Engineer", skills,
                List.of(new Experience("Software Engineer", "Acme", "2020-01", "present", bullets)), List.of());
    }

    @Test
    void keepsBulletsCopiedFromTheFile() {
        var result = checker.check(resumeWith(List.of("Java"),
                List.of("Built REST APIs in Spring Boot used by 40,000 customers")), SOURCE);
        assertThat(result.warnings()).isEmpty();
        assertThat(result.resume().experiences().get(0).bullets()).hasSize(1);
    }

    @Test
    void toleratesSmallRewording() {
        var result = checker.check(resumeWith(List.of(),
                List.of("Built REST APIs with Spring Boot used by 40000 customers")), SOURCE);
        assertThat(result.resume().experiences().get(0).bullets()).hasSize(1);
    }

    @Test
    void removesInventedBulletsAndSkills() {
        var result = checker.check(resumeWith(List.of("Java", "Kubernetes"),
                List.of("Migrated nightly jobs to Spring Batch", "Led a team of 12 engineers at Google")), SOURCE);

        assertThat(result.resume().skills()).containsExactly("Java");
        assertThat(result.resume().experiences().get(0).bullets()).containsExactly("Migrated nightly jobs to Spring Batch");
        assertThat(result.warnings()).hasSize(2)
                .anySatisfy(w -> assertThat(w).contains("Kubernetes"))
                .anySatisfy(w -> assertThat(w).contains("Led a team of 12 engineers"));
    }

    @Test
    void inventedNumbersLowerTheOverlap() {
        // Same sentence with a made-up metric added: 4 new words out of 14 (71%) is below 80%.
        var result = checker.check(resumeWith(List.of(),
                List.of("Built REST APIs in Spring Boot used by 40,000 customers, cutting costs 35 percent")), SOURCE);
        assertThat(result.resume().experiences().get(0).bullets()).isEmpty();
    }
}
