package com.resumematch.config;

import java.time.Clock;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
public class AppConfig {

    @Bean
    Clock clock() {
        return Clock.systemDefaultZone();
    }

    /** Dev: vectors live in memory and vanish on restart, together with the in-memory H2 database. */
    @Bean
    @Profile("!postgres")
    VectorStore inMemoryVectorStore(EmbeddingModel embeddingModel) {
        return SimpleVectorStore.builder(embeddingModel).build();
    }

    /**
     * Postgres / Supabase: vectors go in a pgvector table, searched with cosine distance and an
     * HNSW index. Dimensions must match the embedding model (1536 for text-embedding-3-small).
     */
    @Bean
    @Profile("postgres")
    VectorStore pgVectorStore(JdbcTemplate jdbcTemplate, EmbeddingModel embeddingModel,
                              @Value("${resumematch.vector-dimensions:1536}") int dimensions) {
        return PgVectorStore.builder(jdbcTemplate, embeddingModel)
                .dimensions(dimensions)
                .distanceType(PgVectorStore.PgDistanceType.COSINE_DISTANCE)
                .indexType(PgVectorStore.PgIndexType.HNSW)
                .vectorTableName("resume_bullet_embeddings")
                .initializeSchema(true)
                .build();
    }
}
