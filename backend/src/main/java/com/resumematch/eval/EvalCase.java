package com.resumematch.eval;

import java.util.List;

import com.resumematch.job.JobPosting;
import com.resumematch.matching.Status;
import com.resumematch.resume.Resume;

/**
 * One labelled example: a resume, a job, and what a careful human recruiter says the answer
 * should be for every requirement. Files live in {@code resources/eval/cases/*.json}.
 */
public record EvalCase(String id, String description, Resume resume, JobPosting job,
                       List<Expected> expected, ScoreRange expectedScore) {

    /** @param evidence a phrase the supporting bullet should contain (optional) */
    public record Expected(String requirement, Status status, String evidence, String note) {
    }

    public record ScoreRange(int min, int max) {
        public boolean contains(int score) {
            return score >= min && score <= max;
        }
    }
}
