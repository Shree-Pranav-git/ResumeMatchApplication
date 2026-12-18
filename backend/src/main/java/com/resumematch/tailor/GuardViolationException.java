package com.resumematch.tailor;

import java.util.List;

/** The tailored resume contains something that is not on the original. */
public class GuardViolationException extends RuntimeException {

    private final List<String> problems;

    public GuardViolationException(List<String> problems) {
        super("The tailored resume adds content that is not on your original resume.");
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
