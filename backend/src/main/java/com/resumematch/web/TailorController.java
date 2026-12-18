package com.resumematch.web;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.resumematch.job.JobPosting;
import com.resumematch.resume.ResumeService;
import com.resumematch.resume.StoredResume;
import com.resumematch.tailor.GuardViolationException;
import com.resumematch.tailor.ResumeExporter;
import com.resumematch.tailor.TailorResult;
import com.resumematch.tailor.TailorService;
import com.resumematch.tailor.TailoredResume;

@RestController
@RequestMapping("/api/tailor")
public class TailorController {

    private final ResumeService resumeService;
    private final TailorService tailorService;
    private final ResumeExporter exporter;

    public TailorController(ResumeService resumeService, TailorService tailorService, ResumeExporter exporter) {
        this.resumeService = resumeService;
        this.tailorService = tailorService;
        this.exporter = exporter;
    }

    public record TailorRequest(@NotBlank String resumeId, @NotNull @Valid JobPosting job) {
    }

    public record ExportRequest(@NotBlank String resumeId, @NotNull @Valid TailoredResume tailored,
                                @Size(max = 120) String name, @Size(max = 300) String contactLine) {
    }

    @PostMapping
    public TailorResult tailor(@Valid @RequestBody TailorRequest request) {
        if (request.job().requirements() == null || request.job().requirements().isEmpty()) {
            throw new IllegalArgumentException("Parse the job posting first; it has no requirements.");
        }
        return tailorService.tailor(resumeService.get(request.resumeId()), request.job());
    }

    /**
     * Exports as "docx" or "pdf". The tailored resume is checked against the original again
     * here, so the app never writes a file containing something that is not on the resume.
     */
    @PostMapping("/export/{format}")
    public ResponseEntity<byte[]> export(@PathVariable String format, @Valid @RequestBody ExportRequest request) {
        StoredResume stored = resumeService.get(request.resumeId());
        List<String> problems = tailorService.verify(stored.resume(), request.tailored());
        if (!problems.isEmpty()) throw new GuardViolationException(problems);

        ResumeExporter.Header header = new ResumeExporter.Header(request.name(), request.contactLine());
        byte[] bytes;
        MediaType type;
        switch (format) {
            case "docx" -> {
                bytes = exporter.docx(request.tailored(), stored.resume().education(), header);
                type = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
            }
            case "pdf" -> {
                bytes = exporter.pdf(request.tailored(), stored.resume().education(), header);
                type = MediaType.APPLICATION_PDF;
            }
            default -> throw new IllegalArgumentException("Format must be docx or pdf.");
        }
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("tailored-resume." + format).build().toString())
                .body(bytes);
    }
}
