package com.resumematch.eval;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/**
 * Wraps a real embedding model so each distinct text is embedded once per evaluation run.
 * Keeps the run cheap with a paid API and lets the report say how many texts were embedded.
 */
public class CachingEmbeddingModel implements EmbeddingModel {

    private final EmbeddingModel delegate;
    private final Map<String, float[]> cache = new ConcurrentHashMap<>();
    private final AtomicInteger misses = new AtomicInteger();

    public CachingEmbeddingModel(EmbeddingModel delegate) {
        this.delegate = delegate;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<Embedding> out = new ArrayList<>();
        List<String> texts = request.getInstructions();
        for (int i = 0; i < texts.size(); i++) out.add(new Embedding(embed(texts.get(i)), i));
        return new EmbeddingResponse(out);
    }

    @Override
    public float[] embed(String text) {
        return cache.computeIfAbsent(text, t -> {
            misses.incrementAndGet();
            return delegate.embed(t);
        });
    }

    @Override
    public float[] embed(Document document) {
        return embed(document.getText());
    }

    @Override
    public int dimensions() {
        return delegate.dimensions();
    }

    public int textsEmbedded() {
        return misses.get();
    }
}
