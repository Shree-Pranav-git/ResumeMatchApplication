package com.resumematch.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.YearMonth;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import com.resumematch.config.MatchProperties;
import com.resumematch.job.JobPosting;
import com.resumematch.job.Priority;
import com.resumematch.resume.DateRange;
import com.resumematch.resume.Resume;

class StructuredOutputServiceTest {

    static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    /** A fake model that plays back scripted answers and records what it was sent. */
    static class ScriptedLlm implements LlmClient {
        final Deque<String> answers;
        final List<List<Turn>> calls = new ArrayList<>();
        String lastSystemPrompt;

        ScriptedLlm(String... answers) {
            this.answers = new ArrayDeque<>(List.of(answers));
        }

        @Override
        public String complete(String systemPrompt, List<Turn> conversation) {
            lastSystemPrompt = systemPrompt;
            calls.add(List.copyOf(conversation));
            return answers.removeFirst();
        }
    }

    static final String VALID_RESUME = """
            {"headline":"Engineer","skills":["Java"],
             "experiences":[{"title":"Dev","company":"Acme","startDate":"2020-01","endDate":"present",
                             "bullets":["Built APIs in Java"]}],
             "education":[]}""";

    StructuredOutputService service(LlmClient llm) {
        return new StructuredOutputService(llm, VALIDATOR, MatchProperties.defaults());
    }

    @Test
    void validFirstAnswerIsParsedIntoRecords() {
        ScriptedLlm llm = new ScriptedLlm(VALID_RESUME);
        StructuredResult<Resume> r = service(llm).extract("Extract.", "resume text", Resume.class);

        assertThat(r.attempts()).isEqualTo(1);
        assertThat(r.value().experiences().get(0).company()).isEqualTo("Acme");
        assertThat(r.value().experiences().get(0).bullets()).containsExactly("Built APIs in Java");
        // The JSON schema generated from the record is part of the prompt.
        assertThat(llm.lastSystemPrompt).contains("\"startDate\"").contains("<document>");
    }

    @Test
    void markdownFencedJsonIsAccepted() {
        StructuredResult<Resume> r = service(new ScriptedLlm("```json\n" + VALID_RESUME + "\n```"))
                .extract("Extract.", "text", Resume.class);
        assertThat(r.attempts()).isEqualTo(1);
    }

    @Test
    void brokenJsonIsRepairedOnSecondAttempt() {
        ScriptedLlm llm = new ScriptedLlm("{\"headline\": \"Engineer\", \"skills\": [", VALID_RESUME);
        StructuredResult<Resume> r = service(llm).extract("Extract.", "text", Resume.class);

        assertThat(r.attempts()).isEqualTo(2);
        assertThat(r.repairedProblems()).singleElement().asString().contains("not valid JSON");
        // The repair prompt shows the model its own answer and what was wrong.
        List<LlmClient.Turn> second = llm.calls.get(1);
        assertThat(second).hasSize(3);
        assertThat(second.get(1).fromUser()).isFalse();
        assertThat(second.get(2).text()).contains("rejected").contains("not valid JSON");
    }

    @Test
    void validationErrorsAreFedBackToTheModel() {
        String badDate = VALID_RESUME.replace("\"2020-01\"", "\"Jan 2020\"");
        ScriptedLlm llm = new ScriptedLlm(badDate, VALID_RESUME);
        StructuredResult<Resume> r = service(llm).extract("Extract.", "text", Resume.class);

        assertThat(r.attempts()).isEqualTo(2);
        assertThat(r.repairedProblems().get(0)).contains("experiences[0].startDate").contains("YYYY-MM");
    }

    @Test
    void semanticCheckFailuresAlsoTriggerARetry() {
        String backwards = VALID_RESUME.replace("\"present\"", "\"2019-05\"");
        ScriptedLlm llm = new ScriptedLlm(backwards, VALID_RESUME);
        YearMonth now = YearMonth.of(2026, 12);
        StructuredResult<Resume> r = service(llm).extract("Extract.", "text", Resume.class,
                res -> DateRange.checkExperienceDates(res.experiences(), now));

        assertThat(r.attempts()).isEqualTo(2);
        assertThat(r.repairedProblems().get(0)).contains("is after endDate");
    }

    @Test
    void givesUpAfterMaxAttempts() {
        ScriptedLlm llm = new ScriptedLlm("nope", "still nope", "{}");
        assertThatThrownBy(() -> service(llm).extract("Extract.", "text", Resume.class))
                .isInstanceOf(StructuredOutputException.class)
                .satisfies(e -> assertThat(((StructuredOutputException) e).problemsPerAttempt()).hasSize(3));
        assertThat(llm.calls).hasSize(3);
    }

    @Test
    void jobPostingEnumsAndRequiredFieldsAreValidated() {
        String noRequirements = "{\"title\":\"Dev\",\"company\":null,\"requirements\":[],\"responsibilities\":[]}";
        String good = """
                {"title":"Dev","company":"X","responsibilities":["Build things"],
                 "requirements":[{"text":"3+ years Java","priority":"MUST_HAVE","category":"SKILL",
                                  "skills":["Java"],"minYears":3}]}""";
        StructuredResult<JobPosting> r = service(new ScriptedLlm(noRequirements, good))
                .extract("Extract.", "text", JobPosting.class);

        assertThat(r.attempts()).isEqualTo(2);
        assertThat(r.repairedProblems().get(0)).contains("requirements");
        assertThat(r.value().requirements().get(0).priority()).isEqualTo(Priority.MUST_HAVE);
        assertThat(r.value().requirements().get(0).minYears()).isEqualTo(3);
    }
}
