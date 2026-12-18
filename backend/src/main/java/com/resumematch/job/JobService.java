package com.resumematch.job;

import org.springframework.stereotype.Service;

import com.resumematch.ai.StructuredOutputService;
import com.resumematch.ai.StructuredResult;

/** Pasted job posting text → structured {@link JobPosting}. Job text is never fetched from a URL. */
@Service
public class JobService {

    static final int MAX_LENGTH = 20_000;
    static final int MIN_LENGTH = 80;

    static final String INSTRUCTIONS = """
            You extract the requirements from a job posting.
            Rules:
            - One requirement per item. Split "Java and Kotlin, plus AWS" into separate requirements when they are separate asks.
            - priority is MUST_HAVE for required/essential/minimum qualifications and NICE_TO_HAVE for preferred, \
            bonus, "a plus" or "nice to have". If the posting does not say, use MUST_HAVE for items under \
            "Requirements"/"Qualifications" and NICE_TO_HAVE otherwise.
            - anyOf is true when the requirement accepts any one of its skills ("React, Vue or Angular",             "AWS or GCP"), false when it needs all of them ("Docker and Kubernetes").
            - Do not turn company benefits, salary or legal boilerplate into requirements.
            - Only use information in the posting. Do not invent requirements.""";

    private final StructuredOutputService structuredOutput;

    public JobService(StructuredOutputService structuredOutput) {
        this.structuredOutput = structuredOutput;
    }

    public StructuredResult<JobPosting> parse(String text) {
        if (text == null || text.strip().length() < MIN_LENGTH) {
            throw new IllegalArgumentException("Paste the full job posting (at least " + MIN_LENGTH + " characters).");
        }
        if (text.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("The job posting is too long (over " + MAX_LENGTH + " characters).");
        }
        return structuredOutput.extract(INSTRUCTIONS, text.strip(), JobPosting.class);
    }
}
