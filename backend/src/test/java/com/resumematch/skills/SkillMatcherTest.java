package com.resumematch.skills;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import com.resumematch.config.MatchProperties;

class SkillMatcherTest {

    /** Hand-made 2-D "embeddings" so the expected similarities are obvious. */
    static class FixedEmbeddings implements EmbeddingModel {
        final Map<String, float[]> vectors = Map.of(
                "AWS Lambda", new float[] {1f, 0f},
                "Serverless functions", new float[] {0.95f, 0.31f},   // cosine ≈ 0.95
                "Photoshop", new float[] {0f, 1f});                   // cosine 0
        int calls = 0;

        @Override
        public float[] embed(String text) {
            calls++;
            return vectors.get(text);
        }

        @Override
        public EmbeddingResponse call(EmbeddingRequest request) {
            return new EmbeddingResponse(List.of(new Embedding(embed(request.getInstructions().get(0)), 0)));
        }

        @Override
        public float[] embed(Document document) {
            return embed(document.getText());
        }
    }

    @Test
    void findsRelatedSkillByMeaningAndCachesEmbeddings() {
        FixedEmbeddings model = new FixedEmbeddings();
        SkillMatcher matcher = new SkillMatcher(model, new SkillNormalizer(), MatchProperties.defaults());

        var related = matcher.closest("AWS Lambda", List.of("Photoshop", "Serverless functions"));
        assertThat(related).isPresent();
        assertThat(related.get().resumeSkill()).isEqualTo("Serverless functions");
        assertThat(related.get().similarity()).isGreaterThan(0.9);

        matcher.closest("AWS Lambda", List.of("Photoshop", "Serverless functions"));
        assertThat(model.calls).isEqualTo(3); // second lookup served from the cache
    }

    @Test
    void returnsNothingBelowThreshold() {
        SkillMatcher matcher = new SkillMatcher(new FixedEmbeddings(), new SkillNormalizer(), MatchProperties.defaults());
        assertThat(matcher.closest("AWS Lambda", List.of("Photoshop"))).isEmpty();
    }
}
