package com.resumematch.demo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import com.resumematch.skills.SkillNormalizer;

/**
 * OFFLINE DEMO / TESTS ONLY. A crude stand-in for a real embedding model: each word (and each
 * canonical skill the dictionary recognises) is hashed into one of 512 slots, so texts sharing
 * words point in similar directions. It understands no synonyms, which is exactly the gap a real
 * embedding model fills; compare results with the OpenAI profile to see the difference.
 */
public class HashingEmbeddingModel implements EmbeddingModel {

    static final int DIMENSIONS = 512;
    private static final Set<String> STOP = Set.of("a", "an", "and", "the", "of", "in", "with", "for", "to", "or",
            "on", "at", "by", "from", "that", "as", "is", "are", "experience", "such", "using", "into", "our", "you", "your");

    private final SkillNormalizer normalizer;

    public HashingEmbeddingModel(SkillNormalizer normalizer) {
        this.normalizer = normalizer;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<Embedding> out = new ArrayList<>();
        List<String> texts = request.getInstructions();
        for (int i = 0; i < texts.size(); i++) out.add(new Embedding(vector(texts.get(i)), i));
        return new EmbeddingResponse(out);
    }

    @Override
    public float[] embed(Document document) {
        return vector(document.getText());
    }

    @Override
    public int dimensions() {
        return DIMENSIONS;
    }

    float[] vector(String text) {
        float[] v = new float[DIMENSIONS];
        for (String w : text.toLowerCase(Locale.ROOT).split("[^a-z0-9+#]+")) {
            if (w.isBlank() || STOP.contains(w)) continue;
            add(v, stem(w), 1f);
        }
        for (String skill : normalizer.findKnownSkills(text)) add(v, "skill:" + skill, 2f);
        double norm = 0;
        for (float f : v) norm += f * f;
        if (norm > 0) for (int i = 0; i < v.length; i++) v[i] /= (float) Math.sqrt(norm);
        return v;
    }

    private static void add(float[] v, String token, float weight) {
        v[Math.floorMod(token.hashCode(), DIMENSIONS)] += weight;
    }

    private static String stem(String w) {
        if (w.length() > 5 && w.endsWith("ing")) return w.substring(0, w.length() - 3);
        if (w.length() > 4 && w.endsWith("ed")) return w.substring(0, w.length() - 2);
        if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss")) return w.substring(0, w.length() - 1);
        return w;
    }
}
