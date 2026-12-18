package com.resumematch.resume;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;

/** Reads the plain text out of a PDF or Word file using Apache Tika (through Spring AI's reader). */
@Component
public class ResumeTextExtractor {

    static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "docx", "doc");
    static final int MIN_TEXT_LENGTH = 200;
    static final int MAX_TEXT_LENGTH = 40_000;

    public String extract(byte[] bytes, String filename) {
        String ext = extension(filename);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new InvalidResumeException("Please upload a PDF or Word file (.pdf, .docx, .doc).");
        }
        ByteArrayResource resource = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
        List<Document> docs = new TikaDocumentReader(resource).get();
        String text = docs.stream().map(Document::getText).filter(t -> t != null).collect(Collectors.joining("\n"));
        text = clean(text);
        if (text.length() < MIN_TEXT_LENGTH) {
            throw new InvalidResumeException(
                    "Could not find enough text in this file. If it is a scanned image, export it as a text PDF or Word file.");
        }
        if (text.length() > MAX_TEXT_LENGTH) {
            throw new InvalidResumeException("This file is too long to be a resume (over " + MAX_TEXT_LENGTH + " characters).");
        }
        return text;
    }

    /** Collapses the extra blank lines and spaces Tika leaves behind. */
    static String clean(String text) {
        return text.replace('\u00A0', ' ')
                .replaceAll("[ \\t]+", " ")
                .replaceAll("(?m)^ +| +$", "")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }

    private static String extension(String filename) {
        if (filename == null || !filename.contains(".")) return "";
        return filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }
}
