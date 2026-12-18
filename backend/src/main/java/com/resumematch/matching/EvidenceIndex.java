package com.resumematch.matching;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Component;

import com.resumematch.resume.Education;
import com.resumematch.resume.Experience;
import com.resumematch.resume.Resume;

/**
 * Stores each resume bullet as an embedding in the vector store (pgvector in Postgres, an
 * in-memory store in dev) and answers "which bullets are closest in meaning to this requirement?".
 *
 * <p>Every vector is tagged with its {@code resumeId}, so a search only ever looks at one person's
 * bullets, and deleting a resume deletes its vectors too.
 */
@Component
public class EvidenceIndex {

    public record Hit(Bullet bullet, double similarity) {
    }

    private final VectorStore vectorStore;

    public EvidenceIndex(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    public void index(String resumeId, Resume resume) {
        List<Document> docs = new ArrayList<>();
        for (Bullet b : bullets(resume)) {
            docs.add(new Document(UUID.randomUUID().toString(), b.text(), Map.of(
                    "resumeId", resumeId,
                    "company", b.company(),
                    "title", b.title(),
                    "experienceIndex", b.experienceIndex())));
        }
        if (!docs.isEmpty()) vectorStore.add(docs);
    }

    public List<Hit> search(String resumeId, String query, int topK) {
        SearchRequest request = SearchRequest.builder()
                .query(query)
                .topK(topK)
                .similarityThresholdAll()
                .filterExpression(byResume(resumeId))
                .build();
        List<Document> docs = vectorStore.similaritySearch(request);
        if (docs == null) return List.of();
        return docs.stream()
                .map(d -> new Hit(new Bullet(d.getText(),
                        String.valueOf(d.getMetadata().get("company")),
                        String.valueOf(d.getMetadata().get("title")),
                        ((Number) d.getMetadata().getOrDefault("experienceIndex", 0)).intValue()),
                        d.getScore() == null ? 0 : d.getScore()))
                .toList();
    }

    public void delete(String resumeId) {
        vectorStore.delete(byResume(resumeId));
    }

    public static List<Bullet> bullets(Resume resume) {
        List<Bullet> out = new ArrayList<>();
        for (int i = 0; i < resume.experiences().size(); i++) {
            Experience e = resume.experiences().get(i);
            for (String text : e.bullets()) out.add(new Bullet(text, e.company(), e.title(), i));
        }
        // Education is indexed too, so "Bachelor's in Computer Science or similar" can find it.
        for (Education ed : resume.education()) {
            String text = java.util.stream.Stream.of(ed.degree(), ed.field(), ed.institution(), ed.graduationYear())
                    .filter(s -> s != null && !s.isBlank()).collect(java.util.stream.Collectors.joining(", "));
            out.add(new Bullet(text, ed.institution(), "Education", -1));
        }
        return out;
    }

    private static Filter.Expression byResume(String resumeId) {
        return new FilterExpressionBuilder().eq("resumeId", resumeId).build();
    }
}
