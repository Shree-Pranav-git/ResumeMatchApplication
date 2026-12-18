package com.resumematch.resume;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;

import org.junit.jupiter.api.Test;

class ResumeTextExtractorTest {

    final ResumeTextExtractor extractor = new ResumeTextExtractor();

    @Test
    void readsTextFromWordFile() throws IOException {
        byte[] bytes;
        try (InputStream in = getClass().getResourceAsStream("/sample-resume.docx")) {
            bytes = in.readAllBytes();
        }
        String text = extractor.extract(bytes, "sample-resume.docx");
        assertThat(text).contains("Brightline Payments").contains("Spring Boot").doesNotContain("\n\n\n");
    }

    @Test
    void rejectsOtherFileTypes() {
        assertThatThrownBy(() -> extractor.extract(new byte[10], "resume.exe"))
                .isInstanceOf(InvalidResumeException.class).hasMessageContaining("PDF or Word");
    }

    @Test
    void cleanCollapsesWhitespace() {
        assertThat(ResumeTextExtractor.clean("a\u00A0 \t b\n\n\n\nc  ")).isEqualTo("a b\n\nc");
    }
}
