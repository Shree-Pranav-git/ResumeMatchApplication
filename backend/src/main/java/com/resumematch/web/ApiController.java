package com.resumematch.web;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.resumematch.ai.StructuredResult;
import com.resumematch.job.JobPosting;
import com.resumematch.job.JobService;
import com.resumematch.matching.MatchReport;
import com.resumematch.matching.MatchService;
import com.resumematch.resume.Resume;
import com.resumematch.resume.ResumeService;
import com.resumematch.resume.StoredResume;

@RestController
@RequestMapping("/api")
public class ApiController {

    private final ResumeService resumeService;
    private final JobService jobService;
    private final MatchService matchService;

    public ApiController(ResumeService resumeService, JobService jobService, MatchService matchService) {
        this.resumeService = resumeService;
        this.jobService = jobService;
        this.matchService = matchService;
    }

    public record ResumeResponse(String id, Resume resume, List<String> warnings, String expiresAt,
                                 int attempts, List<String> repairedProblems) {
        static ResumeResponse of(StoredResume s, int attempts, List<String> repaired) {
            return new ResumeResponse(s.id(), s.resume(), s.warnings(), s.expiresAt().toString(), attempts, repaired);
        }
    }

    public record JobRequest(@NotBlank String text) {
    }

    public record JobResponse(JobPosting job, int attempts, List<String> repairedProblems) {
    }

    public record MatchRequest(@NotBlank String resumeId, @Valid JobPosting job) {
    }

    @PostMapping(value = "/resumes", consumes = "multipart/form-data")
    public ResumeResponse upload(@RequestParam("file") MultipartFile file) throws IOException {
        ResumeService.UploadResult r = resumeService.upload(file.getBytes(), file.getOriginalFilename());
        return ResumeResponse.of(r.stored(), r.attempts(), r.repairedProblems());
    }

    @GetMapping("/resumes/{id}")
    public ResumeResponse get(@PathVariable String id) {
        return ResumeResponse.of(resumeService.get(id), 0, List.of());
    }

    /** Deletes the parsed resume and its embeddings straight away. */
    @DeleteMapping("/resumes/{id}")
    public ResponseEntity<Map<String, Object>> delete(@PathVariable String id) {
        boolean deleted = resumeService.delete(id);
        return ResponseEntity.ok(Map.of("id", id, "deleted", deleted));
    }

    @PostMapping("/jobs/parse")
    public JobResponse parseJob(@Valid @RequestBody JobRequest request) {
        StructuredResult<JobPosting> r = jobService.parse(request.text());
        return new JobResponse(r.value(), r.attempts(), r.repairedProblems());
    }

    @PostMapping("/match")
    public MatchReport match(@Valid @RequestBody MatchRequest request) {
        if (request.job() == null || request.job().requirements() == null || request.job().requirements().isEmpty()) {
            throw new IllegalArgumentException("Parse the job posting first; it has no requirements.");
        }
        StoredResume stored = resumeService.get(request.resumeId());
        return matchService.match(stored.id(), stored.resume(), request.job());
    }
}
