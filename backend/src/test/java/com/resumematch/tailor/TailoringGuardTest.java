package com.resumematch.tailor;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.resumematch.resume.Education;
import com.resumematch.resume.Experience;
import com.resumematch.resume.Resume;
import com.resumematch.skills.SkillNormalizer;

class TailoringGuardTest {

    static final String B1 = "Built REST APIs in Java and Spring Boot that process 1.2 million card payments per day";
    static final String B2 = "Cut p95 API latency from 480 ms to 120 ms by adding Redis caching and query indexes in Postgres";
    static final String B3 = "Built a React dashboard in JS for clinic managers";

    static final Resume SOURCE = new Resume("Backend Software Engineer", List.of("Java", "Spring Boot", "JS", "Postgres"),
            List.of(new Experience("Software Engineer", "Brightline Payments", "2022-03", "present", List.of(B1, B2)),
                    new Experience("Junior Developer", "Cedar Health", "2019-07", "2022-02", List.of(B3))),
            List.of(new Education("University of Lakeside", "BSc", "Computer Science", "2019")));

    final TailoringGuard guard = new TailoringGuard(new SkillNormalizer());

    static TailoredResume tailored(String headline, String summary, List<String> skills, List<TailoredBullet> brightline) {
        return new TailoredResume(headline, summary, skills, List.of(
                new TailoredExperience("Software Engineer", "Brightline Payments", "2022-03", "present", brightline),
                new TailoredExperience("Junior Developer", "Cedar Health", "2019-07", "2022-02",
                        List.of(new TailoredBullet("Built a React and JavaScript dashboard for clinic managers", B3)))));
    }

    @Test
    void acceptsRewordingAndReordering() {
        TailoredResume ok = tailored("Backend Software Engineer (Java, Spring Boot)",
                "Backend engineer building Java and Spring Boot REST APIs for card payments.",
                List.of("Spring Boot", "Java", "Postgres"),
                List.of(new TailoredBullet("Cut p95 latency from 480 ms to 120 ms using Redis caching and PostgreSQL indexes", B2),
                        new TailoredBullet("Built Java and Spring Boot REST APIs that process 1.2 million card payments per day", B1)));
        assertThat(guard.check(SOURCE, ok)).isEmpty();
    }

    @Test
    void rejectsNewNumbers() {
        TailoredResume bad = tailored(null, null, List.of(), List.of(
                new TailoredBullet("Built REST APIs in Java that process 1.2 million payments per day, cutting costs 40%", B1),
                new TailoredBullet("Cut p95 API latency by 75% with Redis caching", B2)));
        assertThat(guard.check(SOURCE, bad))
                .anySatisfy(p -> assertThat(p).contains("bullets[0]").contains("[40]"))
                .anySatisfy(p -> assertThat(p).contains("bullets[1]").contains("[75]"));
    }

    @Test
    void numbersMustComeFromTheSameBullet() {
        // 480 is on the resume, but not in B1, so it can't move there.
        TailoredResume bad = tailored(null, null, List.of(), List.of(
                new TailoredBullet("Built REST APIs in Java and Spring Boot handling 480 requests", B1)));
        assertThat(guard.check(SOURCE, bad)).anySatisfy(p -> assertThat(p).contains("[480]"));
    }

    @Test
    void rejectsSkillsTheResumeNeverMentions() {
        TailoredResume bad = tailored(null, "Engineer experienced with Kubernetes.", List.of("Java", "Kubernetes", "Terraform"),
                List.of(new TailoredBullet("Built REST APIs in Java and Spring Boot on Kubernetes that process 1.2 million card payments per day", B1)));
        List<String> problems = guard.check(SOURCE, bad);
        assertThat(problems)
                .anySatisfy(p -> assertThat(p).isEqualTo("skills[1]: \"Kubernetes\" is not on the original resume, so remove it"))
                .anySatisfy(p -> assertThat(p).startsWith("skills[2]").contains("Terraform"))
                .anySatisfy(p -> assertThat(p).startsWith("summary").contains("Kubernetes"))
                .anySatisfy(p -> assertThat(p).startsWith("experiences[0].bullets[0]: adds skill \"Kubernetes\""));
    }

    @Test
    void allowsSkillAliasesThatAreOnTheResume() {
        // "JavaScript" and "PostgreSQL" are the same skills as "JS" and "Postgres".
        TailoredResume ok = tailored(null, null, List.of("JavaScript", "PostgreSQL"), List.of());
        assertThat(guard.check(SOURCE, ok)).isEmpty();
    }

    @Test
    void rejectsInventedCompaniesAndNames() {
        TailoredResume bad = tailored(null, "Engineer who built payment APIs for Visa and Stripe.", List.of(),
                List.of(new TailoredBullet("Built REST APIs in Java and Spring Boot for Acme Bank that process 1.2 million card payments per day", B1)));
        assertThat(guard.check(SOURCE, bad))
                .anySatisfy(p -> assertThat(p).contains("summary").contains("\"Visa\""))
                .anySatisfy(p -> assertThat(p).contains("summary").contains("\"Stripe\""))
                .anySatisfy(p -> assertThat(p).contains("bullets[0]").contains("\"Acme\""));
    }

    @Test
    void newVerbAtTheStartOfABulletIsFine() {
        TailoredResume ok = tailored(null, null, List.of(), List.of(
                new TailoredBullet("Engineered REST APIs in Java and Spring Boot that process 1.2 million card payments per day", B1)));
        assertThat(guard.check(SOURCE, ok)).isEmpty();
    }

    @Test
    void rolesMustBeCopiedExactly() {
        TailoredResume bad = new TailoredResume(null, null, List.of(), List.of(
                new TailoredExperience("Senior Software Engineer", "Brightline Payments", "2022-03", "present", List.of()),
                new TailoredExperience("Junior Developer", "Cedar Health", "2018-01", "2022-02", List.of()),
                new TailoredExperience("Engineer", "Google", "2017-01", "2018-01", List.of())));
        List<String> problems = guard.check(SOURCE, bad);
        assertThat(problems).hasSize(3).allSatisfy(p -> assertThat(p).contains("does not match any original role"));
    }

    @Test
    void bulletsMustComeFromARealOriginalOnce() {
        TailoredResume bad = tailored(null, null, List.of(), List.of(
                new TailoredBullet("Led the payments platform team", "Led the payments platform team"),
                new TailoredBullet("Built REST APIs in Java and Spring Boot", B1),
                new TailoredBullet("Built Spring Boot REST APIs in Java", B1)));
        List<String> problems = guard.check(SOURCE, bad);
        assertThat(problems)
                .anySatisfy(p -> assertThat(p).contains("bullets[0]: sourceBullet is not one of the original bullets"))
                .anySatisfy(p -> assertThat(p).contains("bullets[2]").contains("used twice"));
    }

    @Test
    void rejectsPaddedBullets() {
        TailoredResume bad = new TailoredResume(null, null, List.of(), List.of(
                new TailoredExperience("Junior Developer", "Cedar Health", "2019-07", "2022-02", List.of(new TailoredBullet(
                        "Built a React dashboard in JS for clinic managers, collaborating closely with product, design, operations and "
                                + "leadership stakeholders to deliver measurable improvements in patient experience", B3)))));
        assertThat(guard.check(SOURCE, bad)).singleElement().asString().contains("much longer than its original");
    }

    @Test
    void derivedYearsAreAllowedInTheSummary() {
        TailoredResume withYears = tailored(null, "Backend engineer with 7 years of Java experience.", List.of(), List.of());
        assertThat(guard.check(SOURCE, withYears)).anySatisfy(p -> assertThat(p).contains("[7]"));
        assertThat(guard.check(SOURCE, withYears, Set.of("7"))).isEmpty();
    }

    @Test
    void numberNormalisation() {
        assertThat(TailoringGuard.numbers("40,000 users, 1.2 million, p95, 3.0x")).containsExactly("40000", "1200000", "95", "3");
        assertThat(TailoringGuard.numbers("two engineers, 40k users, 480 ms")).containsExactly("2", "40000", "480");
        assertThat(TailoringGuard.numbers("one of the teams")).isEmpty();
    }

    @Test
    void sameNumberWrittenDifferentlyIsNotAnInvention() {
        TailoredResume ok = tailored(null, null, List.of(), List.of(
                new TailoredBullet("Built REST APIs in Java and Spring Boot that process 1,200,000 card payments per day", B1)));
        assertThat(guard.check(SOURCE, ok)).isEmpty();
    }

    @Test
    void numberWordsAreChecked() {
        Resume src = new Resume(null, List.of(), List.of(new Experience("Lead", "Acme", "2020-01", "present",
                List.of("Mentored two junior developers"))), List.of());
        TailoredResume digit = new TailoredResume(null, null, List.of(), List.of(new TailoredExperience("Lead", "Acme",
                "2020-01", "present", List.of(new TailoredBullet("Mentored 2 junior developers", "Mentored two junior developers")))));
        TailoredResume inflated = new TailoredResume(null, null, List.of(), List.of(new TailoredExperience("Lead", "Acme",
                "2020-01", "present", List.of(new TailoredBullet("Mentored five junior developers", "Mentored two junior developers")))));
        assertThat(guard.check(src, digit)).isEmpty();
        assertThat(guard.check(src, inflated)).singleElement().asString().contains("[5]");
    }
}
