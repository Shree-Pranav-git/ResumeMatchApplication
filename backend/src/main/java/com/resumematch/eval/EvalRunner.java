package com.resumematch.eval;

import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.resumematch.config.MatchProperties;
import com.resumematch.skills.SkillNormalizer;

/**
 * Runs the evaluation and exits. Activate with the {@code eval} profile, either against the real
 * embedding model ({@code eval}) or offline ({@code eval,demo}). No web server is started.
 */
@Component
@Profile("eval")
public class EvalRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EvalRunner.class);

    private final EmbeddingModel embeddingModel;
    private final SkillNormalizer normalizer;
    private final MatchProperties properties;
    private final ConfigurableApplicationContext context;
    private final String embeddingName;
    private final Path outputDir;

    public EvalRunner(EmbeddingModel embeddingModel, SkillNormalizer normalizer, MatchProperties properties,
                      ConfigurableApplicationContext context,
                      @Value("${spring.ai.openai.embedding.options.model:unknown}") String openAiModel,
                      @Value("${resumematch.eval-output-dir:eval-reports}") String outputDir) {
        this.embeddingModel = embeddingModel;
        this.normalizer = normalizer;
        this.properties = properties;
        this.context = context;
        boolean offline = embeddingModel.getClass().getSimpleName().startsWith("Hashing");
        this.embeddingName = offline ? "word hashing (offline demo, no synonyms)" : "OpenAI " + openAiModel;
        this.outputDir = Path.of(outputDir);
    }

    @Override
    public void run(ApplicationArguments args) {
        EvalReport report = new EvalService(embeddingModel, embeddingName, normalizer, properties).run();
        Path written = EvalReportWriter.write(report, outputDir);
        log.info("Evaluation: status accuracy {} ({}/{}), overclaims {}, underclaims {}, guard recall {} precision {}",
                report.current().accuracy(), report.current().correct(), report.requirements(),
                report.current().overclaims(), report.current().underclaims(),
                report.guard().recall(), report.guard().precision());
        log.info("Best thresholds in sweep: low {} high {} → accuracy {}",
                report.best().semanticLow(), report.best().semanticHigh(), report.best().accuracy());
        log.info("Report written to {}", written.toAbsolutePath());
        System.exit(SpringApplication.exit(context, () -> 0));
    }
}
