package com.resumematch.resume;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

/**
 * Guards against made-up content. The model is told to copy bullets word for word, but models
 * sometimes "improve" or invent text. Every bullet and skill it returns is checked against the
 * words actually present in the uploaded file; anything that is not there is removed and
 * reported as a warning, so it can never be shown as evidence for a match.
 *
 * <p>Example: source says "Built REST APIs in Spring Boot used by 40,000 customers". A returned
 * bullet "Built REST APIs with Spring Boot used by 40,000 customers" shares 8 of 9 words and
 * passes; "Led a team of 12 engineers at Google" shares almost none and is dropped.
 */
@Component
public class GroundingChecker {

    /** Share of a bullet's words that must appear in the source text. */
    static final double MIN_BULLET_OVERLAP = 0.8;

    public record Result(Resume resume, List<String> warnings) {
    }

    public Result check(Resume resume, String sourceText) {
        Set<String> sourceWords = words(sourceText);
        String normalizedSource = " " + String.join(" ", wordList(sourceText)) + " ";
        List<String> warnings = new ArrayList<>();

        List<String> skills = new ArrayList<>();
        for (String skill : resume.skills()) {
            String normalizedSkill = String.join(" ", wordList(skill));
            if (normalizedSkill.isEmpty() || normalizedSource.contains(" " + normalizedSkill + " ")) {
                skills.add(skill.trim());
            } else {
                warnings.add("Removed skill not found in your file: \"" + skill + "\"");
            }
        }

        List<Experience> experiences = new ArrayList<>();
        for (Experience e : resume.experiences()) {
            List<String> bullets = new ArrayList<>();
            for (String bullet : e.bullets()) {
                if (overlap(bullet, sourceWords) >= MIN_BULLET_OVERLAP) {
                    bullets.add(bullet.trim());
                } else {
                    warnings.add("Removed a bullet under " + e.company() + " that does not match your file: \"" + bullet + "\"");
                }
            }
            experiences.add(new Experience(e.title(), e.company(), e.startDate(), e.endDate(), bullets));
        }
        return new Result(new Resume(resume.headline(), skills, experiences, resume.education()), warnings);
    }

    static double overlap(String text, Set<String> sourceWords) {
        List<String> words = wordList(text);
        if (words.isEmpty()) return 0;
        long found = words.stream().filter(sourceWords::contains).count();
        return (double) found / words.size();
    }

    static Set<String> words(String text) {
        return new HashSet<>(wordList(text));
    }

    /** Lower-cased words with accents and punctuation removed; "40,000" becomes "40000". */
    static List<String> wordList(String text) {
        String n = Normalizer.normalize(text, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("(?<=\\d)[,.](?=\\d{3}\\b)", "");
        return Arrays.stream(n.split("[^a-z0-9+#]+"))
                .filter(w -> !w.isBlank())
                .collect(Collectors.toList());
    }
}
