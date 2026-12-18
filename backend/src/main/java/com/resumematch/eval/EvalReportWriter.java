package com.resumematch.eval;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

import tools.jackson.databind.json.JsonMapper;

/** Writes the report as Markdown (to read) and JSON (to compare runs or chart later). */
public final class EvalReportWriter {

    private EvalReportWriter() {
    }

    public static Path write(EvalReport r, Path dir) {
        try {
            Files.createDirectories(dir);
            String stamp = r.runAt().replace(":", "").replace("-", "").substring(0, 15);
            Path md = dir.resolve("eval-" + stamp + ".md");
            Files.writeString(md, markdown(r), StandardCharsets.UTF_8);
            Files.writeString(dir.resolve("eval-" + stamp + ".json"),
                    JsonMapper.builder().build().writerWithDefaultPrettyPrinter().writeValueAsString(r), StandardCharsets.UTF_8);
            Files.writeString(dir.resolve("latest.md"), markdown(r), StandardCharsets.UTF_8);
            return md;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static String markdown(EvalReport r) {
        EvalReport.Scores s = r.current();
        StringBuilder md = new StringBuilder();
        md.append("# Resume Match evaluation\n\n");
        md.append("- Run: ").append(r.runAt()).append('\n');
        md.append("- Embedding model: ").append(r.embeddingModel()).append('\n');
        md.append("- ").append(r.cases()).append(" cases, ").append(r.requirements()).append(" labelled requirements, ")
                .append(r.textsEmbedded()).append(" distinct texts embedded\n\n");

        md.append("## Matching, with the current thresholds (low ").append(s.semanticLow()).append(", high ")
                .append(s.semanticHigh()).append(")\n\n");
        md.append("| Metric | Value | What it means |\n|---|---|---|\n");
        md.append(row("Status accuracy", pct(s.accuracy()) + " (" + s.correct() + "/" + r.requirements() + ")",
                "requirements where our ✅/🟡/❌ equals the human label"));
        md.append(row("Overclaims", String.valueOf(s.overclaims()), "we said MATCHED, human said MISSING (false hope: worst error)"));
        md.append(row("Underclaims", String.valueOf(s.underclaims()), "we said MISSING, human said MATCHED (real experience missed)"));
        md.append(row("Evidence hit rate", pct(s.evidenceHitRate()), "the expected bullet is among the evidence shown"));
        md.append(row("Overall score in range", s.scoresInRange() + "/" + r.cases(), "case score inside the human's expected range"));
        md.append('\n');

        md.append("Confusion matrix (rows = human label, columns = app):\n\n| | MATCHED | PARTIAL | MISSING |\n|---|---|---|---|\n");
        for (Map.Entry<String, Map<String, Integer>> e : s.confusion().entrySet()) {
            md.append("| **").append(e.getKey()).append("** | ").append(e.getValue().get("MATCHED")).append(" | ")
                    .append(e.getValue().get("PARTIAL")).append(" | ").append(e.getValue().get("MISSING")).append(" |\n");
        }
        md.append("\n| Status | Precision | Recall | Labels |\n|---|---|---|---|\n");
        s.perStatus().forEach((k, v) -> md.append("| ").append(k).append(" | ").append(pct(v.precision())).append(" | ")
                .append(pct(v.recall())).append(" | ").append(v.support()).append(" |\n"));

        md.append("\n### Per case\n\n| Case | Score | Expected | Statuses right |\n|---|---|---|---|\n");
        for (EvalReport.CaseResult c : s.perCase()) {
            md.append("| ").append(c.id()).append(" | ").append(c.score()).append(c.inRange() ? "" : " ⚠️").append(" | ")
                    .append(c.expectedMin()).append("–").append(c.expectedMax()).append(" | ")
                    .append(c.correct()).append("/").append(c.total()).append(" |\n");
        }

        md.append("\n### Disagreements\n\n");
        if (s.misses().isEmpty()) md.append("None.\n");
        for (EvalReport.Miss m : s.misses()) {
            md.append("- **").append(m.caseId()).append("**: \"").append(m.requirement()).append("\": human ")
                    .append(m.expected()).append(", app ").append(m.actual()).append(" (score ").append(m.score()).append(")\n");
            if (m.note() != null) md.append("  - Label note: ").append(m.note()).append('\n');
            md.append("  - App's reason: ").append(m.explanation()).append('\n');
        }

        md.append("\n## Threshold sweep\n\nSame signals, re-scored with other `semantic-low` / `semantic-high` values.\n\n");
        md.append("| low | high | accuracy | overclaims | underclaims |\n|---|---|---|---|---|\n");
        for (EvalReport.SweepPoint p : r.sweep()) {
            boolean isBest = p.equals(r.best());
            md.append("| ").append(p.semanticLow()).append(" | ").append(p.semanticHigh()).append(" | ")
                    .append(isBest ? "**" + pct(p.accuracy()) + "**" : pct(p.accuracy())).append(" | ")
                    .append(p.overclaims()).append(" | ").append(p.underclaims()).append(" |\n");
        }
        md.append("\nBest: low ").append(r.best().semanticLow()).append(", high ").append(r.best().semanticHigh())
                .append(" → ").append(pct(r.best().accuracy())).append(". With only ").append(r.requirements())
                .append(" labels, treat small differences as noise; add cases before trusting a change.\n");

        EvalReport.GuardScores g = r.guard();
        md.append("\n## Invention guard\n\n");
        md.append("| Metric | Value | What it means |\n|---|---|---|\n");
        md.append(row("Recall", pct(g.recall()) + " (" + g.truePositives() + "/" + (g.truePositives() + g.falseNegatives()) + ")",
                "of the rewrites that invent something, how many were blocked"));
        md.append(row("Precision", pct(g.precision()) + " (" + g.truePositives() + "/" + (g.truePositives() + g.falsePositives()) + ")",
                "of the rewrites blocked, how many really invented something"));
        md.append(row("Accuracy", pct(g.accuracy()) + " of " + g.cases(), "right call either way"));
        md.append('\n');
        for (EvalReport.GuardMiss m : g.misses()) {
            md.append("- ").append(m.kind().equals("missed invention") ? "❌ **Missed invention**" : "⚠️ **False alarm**")
                    .append(" (").append(m.why()).append("): \"").append(m.tailored()).append("\"");
            if (!m.guardSaid().isEmpty()) md.append(" (guard said: ").append(String.join("; ", m.guardSaid())).append(")");
            md.append('\n');
        }
        return md.toString();
    }

    private static String row(String a, String b, String c) {
        return "| " + a + " | " + b + " | " + c + " |\n";
    }

    private static String pct(double v) {
        return String.format(Locale.ROOT, "%.0f%%", v * 100);
    }
}
