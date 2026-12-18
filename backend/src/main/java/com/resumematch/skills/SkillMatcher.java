package com.resumematch.skills;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

import com.resumematch.config.MatchProperties;
import com.resumematch.matching.Vectors;

/**
 * Second layer of skill normalisation: when the dictionary has no exact match, compare skill
 * names by meaning using embeddings. Example: the job wants "AWS Lambda" and the resume lists
 * "Serverless functions"; they share no words, but their embeddings are close, so we report a
 * related (not exact) skill with the similarity number so the user can judge it.
 *
 * <p>Embeddings are cached per skill name because the same names repeat across requirements.
 */
@Component
public class SkillMatcher {

    public record RelatedSkill(String resumeSkill, double similarity) {
    }

    private final EmbeddingModel embeddingModel;
    private final SkillNormalizer normalizer;
    private final double threshold;
    private final Map<String, float[]> cache = new ConcurrentHashMap<>();

    public SkillMatcher(EmbeddingModel embeddingModel, SkillNormalizer normalizer, MatchProperties properties) {
        this.embeddingModel = embeddingModel;
        this.normalizer = normalizer;
        this.threshold = properties.skillSimilarity();
    }

    /** The resume skill closest in meaning to {@code requiredSkill}, if it is close enough. */
    public Optional<RelatedSkill> closest(String requiredSkill, Collection<String> resumeSkills) {
        if (resumeSkills.isEmpty()) return Optional.empty();
        float[] target = embed(requiredSkill);
        RelatedSkill best = null;
        for (String candidate : resumeSkills) {
            double sim = Vectors.cosine(target, embed(candidate));
            if (best == null || sim > best.similarity()) best = new RelatedSkill(candidate, sim);
        }
        return best != null && best.similarity() >= threshold ? Optional.of(best) : Optional.empty();
    }

    private float[] embed(String skill) {
        String canonical = normalizer.canonicalize(skill);
        if (cache.size() > 5_000) cache.clear();
        return cache.computeIfAbsent(canonical, embeddingModel::embed);
    }
}
