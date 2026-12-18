package com.resumematch.tailor;

import java.util.List;

import com.resumematch.resume.Education;

/**
 * @param tailored         the reworded, reordered resume (always guard-clean)
 * @param education        copied unchanged from the original; the model never touches it
 * @param changes          each bullet next to its original, so the user can see every edit
 * @param attempts         model calls used (1 = first answer passed the guard)
 * @param rejectedProblems what the guard rejected in earlier answers
 * @param fallback         true when every AI answer was rejected and we only reordered originals
 */
public record TailorResult(
        TailoredResume tailored,
        List<Education> education,
        List<Change> changes,
        int attempts,
        List<String> rejectedProblems,
        boolean fallback,
        List<String> notes) {

    public record Change(String company, String original, String tailored, boolean reworded) {
    }
}
