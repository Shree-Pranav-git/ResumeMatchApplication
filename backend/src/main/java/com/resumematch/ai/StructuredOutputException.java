package com.resumematch.ai;

import java.util.List;

/** Thrown when the model still has not produced valid JSON after every allowed attempt. */
public class StructuredOutputException extends RuntimeException {

    private final List<String> problemsPerAttempt;

    public StructuredOutputException(String message, List<String> problemsPerAttempt) {
        super(message + " Problems: " + problemsPerAttempt);
        this.problemsPerAttempt = List.copyOf(problemsPerAttempt);
    }

    public List<String> problemsPerAttempt() {
        return problemsPerAttempt;
    }
}
