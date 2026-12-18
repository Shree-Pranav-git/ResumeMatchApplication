package com.resumematch.resume;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.resumematch.ai.StructuredOutputService;
import com.resumematch.ai.StructuredResult;
import com.resumematch.config.MatchProperties;
import com.resumematch.matching.EvidenceIndex;

/** Upload pipeline: file → text (Tika) → structured Resume (LLM) → grounding check → store + index. */
@Service
public class ResumeService {

    private static final Logger log = LoggerFactory.getLogger(ResumeService.class);

    static final String INSTRUCTIONS = """
            You extract structured data from a resume.
            Rules:
            - Copy every experience bullet point word for word. Do not shorten, merge, reword or invent bullets.
            - List skills exactly as written in the resume. Do not add skills that are not written there.
            - Dates: YYYY-MM when the month is known, YYYY when only the year is known, "present" for current roles.
            - Do not extract the person's name, email, phone number, address or links.
            - If a section is missing, return an empty list for it.""";

    public record UploadResult(StoredResume stored, int attempts, List<String> repairedProblems) {
    }

    private final ResumeTextExtractor extractor;
    private final StructuredOutputService structuredOutput;
    private final GroundingChecker groundingChecker;
    private final ResumeRepository repository;
    private final EvidenceIndex evidenceIndex;
    private final Duration retention;
    private final Clock clock;

    public ResumeService(ResumeTextExtractor extractor, StructuredOutputService structuredOutput,
                         GroundingChecker groundingChecker, ResumeRepository repository,
                         EvidenceIndex evidenceIndex, MatchProperties properties, Clock clock) {
        this.extractor = extractor;
        this.structuredOutput = structuredOutput;
        this.groundingChecker = groundingChecker;
        this.repository = repository;
        this.evidenceIndex = evidenceIndex;
        this.retention = Duration.ofHours(properties.retentionHours());
        this.clock = clock;
    }

    public UploadResult upload(byte[] bytes, String filename) {
        String text = extractor.extract(bytes, filename);
        YearMonth now = YearMonth.now(clock);
        StructuredResult<Resume> parsed = structuredOutput.extract(INSTRUCTIONS, text, Resume.class,
                r -> DateRange.checkExperienceDates(r.experiences(), now));

        GroundingChecker.Result grounded = groundingChecker.check(parsed.value(), text);
        List<String> warnings = new ArrayList<>(grounded.warnings());
        if (grounded.resume().experiences().isEmpty()) {
            warnings.add("No work experience was found, so requirements can only match your skills list.");
        }

        Instant created = clock.instant();
        StoredResume stored = new StoredResume(UUID.randomUUID().toString(), grounded.resume(), warnings,
                created, created.plus(retention));
        repository.save(stored);
        evidenceIndex.index(stored.id(), stored.resume());
        return new UploadResult(stored, parsed.attempts(), parsed.repairedProblems());
    }

    public StoredResume get(String id) {
        return repository.find(id).orElseThrow(() -> new ResumeNotFoundException(id));
    }

    public boolean delete(String id) {
        evidenceIndex.delete(id);
        return repository.delete(id);
    }

    /** Deletes resumes past their retention time, every 15 minutes. */
    @Scheduled(fixedDelayString = "PT15M", initialDelayString = "PT1M")
    public void purgeExpired() {
        List<String> expired = repository.findExpiredIds(clock.instant());
        expired.forEach(this::delete);
        if (!expired.isEmpty()) {
            log.info("Deleted {} expired resume(s)", expired.size());
        }
    }
}
