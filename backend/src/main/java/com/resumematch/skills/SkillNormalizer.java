package com.resumematch.skills;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Maps the many ways people write a skill to one canonical name, using the small dictionary in
 * {@code skills/aliases.json}.
 *
 * <ul>
 *   <li>{@code canonicalize("JS")} → "JavaScript"; {@code canonicalize("postgres")} → "PostgreSQL";
 *       unknown skills come back trimmed but otherwise unchanged ("Snowflake" → "Snowflake").</li>
 *   <li>{@code mentions("Built dashboards in React.js", "React")} → true, because "React.js" is an
 *       alias of React. Matching respects word edges, so "Java" is not found inside "JavaScript".</li>
 * </ul>
 *
 * The dictionary handles the common, unambiguous cases cheaply and predictably. Anything it does
 * not know falls back to embedding similarity in {@link SkillMatcher}.
 */
@Component
public class SkillNormalizer {

    record Entry(String canonical, List<String> aliases, Boolean caseSensitive) {
        Entry {
            aliases = aliases == null ? List.of() : aliases;
            caseSensitive = Boolean.TRUE.equals(caseSensitive);
        }
    }

    private final Map<String, String> canonicalByKey = new HashMap<>();
    private final Map<String, List<Pattern>> patternsByCanonical = new HashMap<>();

    public SkillNormalizer() {
        this(loadDefault());
    }

    SkillNormalizer(List<Entry> entries) {
        for (Entry e : entries) {
            List<String> forms = new ArrayList<>();
            forms.add(e.canonical());
            forms.addAll(e.aliases());
            List<Pattern> patterns = new ArrayList<>();
            for (String form : forms) {
                canonicalByKey.put(key(form), e.canonical());
                patterns.add(wordPattern(form, e.caseSensitive()));
            }
            patternsByCanonical.put(e.canonical(), patterns);
        }
    }

    /** The canonical name for a skill, or the trimmed input if the dictionary does not know it. */
    public String canonicalize(String raw) {
        String trimmed = raw.strip().replaceAll("\\s+", " ");
        return canonicalByKey.getOrDefault(key(trimmed), trimmed);
    }

    public boolean isKnown(String raw) {
        return canonicalByKey.containsKey(key(raw));
    }

    /** Canonicalizes a list, dropping duplicates ("JS", "JavaScript" → ["JavaScript"]). */
    public List<String> canonicalizeAll(List<String> raw) {
        Set<String> out = new LinkedHashSet<>();
        for (String r : raw) {
            if (r != null && !r.isBlank()) out.add(canonicalize(r));
        }
        return List.copyOf(out);
    }

    /** Does this text mention the skill (under its canonical name or any alias)? */
    public boolean mentions(String text, String skill) {
        String canonical = canonicalize(skill);
        List<Pattern> patterns = patternsByCanonical.get(canonical);
        if (patterns == null) {
            patterns = List.of(wordPattern(canonical, false));
        }
        return patterns.stream().anyMatch(p -> p.matcher(text).find());
    }

    /** All dictionary skills mentioned in the text, as canonical names. */
    public Set<String> findKnownSkills(String text) {
        Set<String> found = new LinkedHashSet<>();
        patternsByCanonical.forEach((canonical, patterns) -> {
            if (patterns.stream().anyMatch(p -> p.matcher(text).find())) found.add(canonical);
        });
        return found;
    }

    /** Lookup key: lower case, ignoring spaces, dots, dashes and underscores ("Node.js" = "nodejs"). */
    static String key(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[\\s._\\-]+", "");
    }

    private static Pattern wordPattern(String form, boolean caseSensitive) {
        String regex = "(?<![A-Za-z0-9+#])" + Pattern.quote(form) + "(?![A-Za-z0-9+#])";
        return caseSensitive ? Pattern.compile(regex) : Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
    }

    private static List<Entry> loadDefault() {
        try (InputStream in = SkillNormalizer.class.getResourceAsStream("/skills/aliases.json")) {
            if (in == null) throw new IllegalStateException("skills/aliases.json is missing");
            return JsonMapper.builder().build().readValue(in, new TypeReference<List<Entry>>() { });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
