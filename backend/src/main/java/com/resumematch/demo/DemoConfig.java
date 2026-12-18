package com.resumematch.demo;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import com.resumematch.skills.SkillNormalizer;

/** Offline models for {@code --spring.profiles.active=demo}: no API key, no network, canned answers. */
@Configuration
@Profile("demo")
public class DemoConfig {

    @Bean
    ChatModel demoChatModel() {
        return new DemoChatModel();
    }

    @Bean
    EmbeddingModel demoEmbeddingModel(SkillNormalizer normalizer) {
        return new HashingEmbeddingModel(normalizer);
    }
}
