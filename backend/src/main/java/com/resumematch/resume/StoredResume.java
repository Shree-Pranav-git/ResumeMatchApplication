package com.resumematch.resume;

import java.time.Instant;
import java.util.List;

/** What we keep about an upload: the structured resume and warnings. Never the original file. */
public record StoredResume(String id, Resume resume, List<String> warnings, Instant createdAt, Instant expiresAt) {
}
