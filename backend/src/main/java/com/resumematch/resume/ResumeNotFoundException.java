package com.resumematch.resume;

public class ResumeNotFoundException extends RuntimeException {
    public ResumeNotFoundException(String id) {
        super("No resume with id " + id + " (it may have expired or been deleted).");
    }
}
