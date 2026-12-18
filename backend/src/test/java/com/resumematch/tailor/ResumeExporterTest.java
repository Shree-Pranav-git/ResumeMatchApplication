package com.resumematch.tailor;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.core.io.ByteArrayResource;

public class ResumeExporterTest {

    final ResumeExporter exporter = new ResumeExporter();
    final ResumeExporter.Header header = new ResumeExporter.Header("Jordan Avery", "jordan@example.com · Springfield");

    @Test
    void wordFileContainsEverySection() {
        byte[] docx = exporter.docx(TailorServiceTest.CLEAN, TailoringGuardTest.SOURCE.education(), header);
        String text = readBack(docx, "x.docx");
        assertThat(text).contains("Jordan Avery", "SUMMARY", "SKILLS", "Postgres · Java", "EXPERIENCE",
                "Software Engineer — Brightline Payments", "2022-03 – Present",
                "Cut p95 API latency from 480 ms", "EDUCATION", "BSc, Computer Science, University of Lakeside, 2019");
    }

    @Test
    void pdfIsValidAndReadable() {
        byte[] pdf = exporter.pdf(TailorServiceTest.CLEAN, TailoringGuardTest.SOURCE.education(), header);
        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
        String text = readBack(pdf, "x.pdf");
        assertThat(text).contains("Jordan Avery", "Brightline Payments", "1.2 million card payments", "University of Lakeside");
    }

    @Test
    void headerIsOptional() {
        byte[] docx = exporter.docx(TailorServiceTest.CLEAN, List.of(), new ResumeExporter.Header(null, " "));
        assertThat(readBack(docx, "x.docx")).doesNotContain("EDUCATION").contains("EXPERIENCE");
    }

    public static String readBack(byte[] bytes, String name) {
        ByteArrayResource r = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return name;
            }
        };
        return new TikaDocumentReader(r).get().get(0).getText();
    }
}
