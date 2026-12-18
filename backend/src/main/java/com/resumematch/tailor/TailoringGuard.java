package com.resumematch.tailor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.resumematch.resume.Experience;
import com.resumematch.resume.Resume;
import com.resumematch.skills.SkillNormalizer;

/**
 * The rule that the tailored resume may only <b>reword and reorder</b>. It compares the AI's
 * version with the original and lists every place where something new appeared:
 *
 * <ul>
 *   <li><b>Roles</b>: company, title and dates must be copied unchanged; no extra roles.</li>
 *   <li><b>Provenance</b>: each bullet names the original bullet it came from, which must exist in
 *       that role and be used once.</li>
 *   <li><b>Numbers</b>: a bullet may only contain numbers from its own original bullet. "Cut
 *       latency 75%" is rejected if the original said "480 ms to 120 ms" (75 is new, even if true).</li>
 *   <li><b>Skills</b>: no skill from the dictionary that the resume never mentions (adding
 *       "Kubernetes" because the job wants it is exactly what this stops).</li>
 *   <li><b>Names</b>: no new capitalised names mid-sentence, which catches invented companies,
 *       products and clients ("for Google", "using Snowflake").</li>
 *   <li><b>Length</b>: a bullet may not grow beyond 1.6× its original plus 4 words.</li>
 * </ul>
 *
 * The list of problems is fed back to the model by the repair loop; if it never comes back
 * clean, the tailor service falls back to reordering the original bullets.
 */
@Component
public class TailoringGuard {

    private static final Pattern NUMBER = Pattern.compile("\\d+(?:[.,]\\d+)*");
    private static final Pattern CAPITALISED = Pattern.compile("(?<![\\w])[A-Z][A-Za-z0-9&+#.]*[A-Za-z0-9+#]|(?<![\\w])[A-Z](?![\\w])");
    private static final Set<String> HARMLESS_CAPITALISED = Set.of("I", "A", "An", "The", "And", "Or", "Of", "In", "On",
            "For", "With", "To", "By", "At", "As", "From", "Into", "Across", "Using", "Via", "Per");

    private final SkillNormalizer normalizer;

    public TailoringGuard(SkillNormalizer normalizer) {
        this.normalizer = normalizer;
    }

    public List<String> check(Resume source, TailoredResume tailored) {
        return check(source, tailored, Set.of());
    }

    /**
     * @param derivedNumbers numbers the app itself worked out from the resume and allows in the
     *                       summary, e.g. "7" for 7.5 years of experience
     */
    public List<String> check(Resume source, TailoredResume tailored, Set<String> derivedNumbers) {
        List<String> problems = new ArrayList<>();
        String allSourceText = sourceText(source);
        Set<String> sourceWords = lowerWords(allSourceText);
        Set<String> sourceNumbers = numbers(allSourceText);
        sourceNumbers.addAll(derivedNumbers);
        Set<String> sourceSkills = sourceSkills(source);

        checkFreeText("headline", tailored.headline(), sourceWords, sourceNumbers, sourceSkills, problems);
        checkFreeText("summary", tailored.summary(), sourceWords, sourceNumbers, sourceSkills, problems);

        for (int i = 0; i < tailored.skills().size(); i++) {
            String skill = tailored.skills().get(i);
            if (!isSourceSkill(skill, sourceSkills, allSourceText)) {
                problems.add("skills[" + i + "]: \"" + skill + "\" is not on the original resume, so remove it");
            }
        }

        Set<Integer> usedRoles = new HashSet<>();
        for (int i = 0; i < tailored.experiences().size(); i++) {
            TailoredExperience te = tailored.experiences().get(i);
            int roleIndex = findRole(source, te);
            if (roleIndex < 0) {
                problems.add("experiences[" + i + "]: \"" + te.title() + " at " + te.company() + " (" + te.startDate() + " to "
                        + te.endDate() + ")\" does not match any original role (copy company, title and dates exactly)");
                continue;
            }
            if (!usedRoles.add(roleIndex)) {
                problems.add("experiences[" + i + "]: the role at " + te.company() + " appears twice");
                continue;
            }
            checkBullets(i, source.experiences().get(roleIndex), te, sourceWords, sourceSkills, problems);
        }
        return problems;
    }

    private void checkBullets(int expIndex, Experience original, TailoredExperience te, Set<String> sourceWords,
                              Set<String> sourceSkills, List<String> problems) {
        Set<String> used = new HashSet<>();
        for (int j = 0; j < te.bullets().size(); j++) {
            TailoredBullet b = te.bullets().get(j);
            String where = "experiences[" + expIndex + "].bullets[" + j + "]";
            String origin = original.bullets().stream()
                    .filter(o -> squash(o).equals(squash(b.sourceBullet()))).findFirst().orElse(null);
            if (origin == null) {
                problems.add(where + ": sourceBullet is not one of the original bullets for " + original.company() + " (copy it exactly)");
                continue;
            }
            if (!used.add(origin)) {
                problems.add(where + ": the original bullet \"" + shorten(origin) + "\" is used twice");
            }
            Set<String> newNumbers = new LinkedHashSet<>(numbers(b.text()));
            newNumbers.removeAll(numbers(origin));
            if (!newNumbers.isEmpty()) {
                problems.add(where + ": adds number(s) " + newNumbers + " that are not in its original bullet");
            }
            newSkills(b.text(), sourceSkills).forEach(s ->
                    problems.add(where + ": adds skill \"" + s + "\" that is not on the original resume"));
            newNames(b.text(), sourceWords).forEach(n ->
                    problems.add(where + ": adds the name \"" + n + "\" that is not on the original resume"));
            int originalWords = wordCount(origin);
            if (wordCount(b.text()) > originalWords * 1.6 + 4) {
                problems.add(where + ": is much longer than its original (" + wordCount(b.text()) + " vs " + originalWords
                        + " words), so reword instead of adding");
            }
        }
    }

    private void checkFreeText(String field, String text, Set<String> sourceWords, Set<String> sourceNumbers,
                               Set<String> sourceSkills, List<String> problems) {
        if (text == null || text.isBlank()) return;
        Set<String> newNumbers = new LinkedHashSet<>(numbers(text));
        newNumbers.removeAll(sourceNumbers);
        if (!newNumbers.isEmpty()) problems.add(field + ": adds number(s) " + newNumbers + " that are not on the resume");
        newSkills(text, sourceSkills).forEach(s -> problems.add(field + ": adds skill \"" + s + "\" that is not on the resume"));
        newNames(text, sourceWords).forEach(n -> problems.add(field + ": adds the name \"" + n + "\" that is not on the resume"));
    }

    private int findRole(Resume source, TailoredExperience te) {
        for (int i = 0; i < source.experiences().size(); i++) {
            Experience e = source.experiences().get(i);
            if (squash(e.company()).equals(squash(te.company())) && squash(e.title()).equals(squash(te.title()))
                    && e.startDate().equalsIgnoreCase(te.startDate().trim()) && e.endDate().equalsIgnoreCase(te.endDate().trim())) {
                return i;
            }
        }
        return -1;
    }

    private Set<String> sourceSkills(Resume source) {
        Set<String> skills = new HashSet<>(normalizer.canonicalizeAll(source.skills()));
        skills.addAll(normalizer.findKnownSkills(sourceText(source)));
        return skills;
    }

    private boolean isSourceSkill(String skill, Set<String> sourceSkills, String sourceText) {
        return sourceSkills.contains(normalizer.canonicalize(skill)) || normalizer.mentions(sourceText, skill);
    }

    /** Known skills named in the text that the resume never mentions. */
    private List<String> newSkills(String text, Set<String> sourceSkills) {
        return normalizer.findKnownSkills(text).stream().filter(s -> !sourceSkills.contains(s)).toList();
    }

    /**
     * Capitalised words that are not at the start of a sentence and not anywhere in the resume.
     * "Built APIs for Google" → "Google". Sentence-initial words are skipped, because rewording
     * often starts a bullet with a new verb ("Engineered", "Delivered").
     */
    List<String> newNames(String text, Set<String> sourceWords) {
        List<String> found = new ArrayList<>();
        Matcher m = CAPITALISED.matcher(text);
        while (m.find()) {
            String token = m.group();
            if (isSentenceStart(text, m.start()) || HARMLESS_CAPITALISED.contains(token)) continue;
            if (normalizer.isKnown(token)) continue; // skills are judged by the skill rule, not here
            boolean known = lowerWords(token).stream().allMatch(sourceWords::contains);
            if (!known && !found.contains(token)) found.add(token);
        }
        return found;
    }

    private static boolean isSentenceStart(String text, int index) {
        int i = index - 1;
        while (i >= 0 && Character.isWhitespace(text.charAt(i))) i--;
        return i < 0 || ".!?:;•-–—(\"“".indexOf(text.charAt(i)) >= 0;
    }

    private static final List<String> NUMBER_WORDS = List.of("zero", "one", "two", "three", "four", "five", "six",
            "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
            "seventeen", "eighteen", "nineteen", "twenty");
    private static final Pattern NUMBER_WORD = Pattern.compile("(?i)\\b(" + String.join("|", NUMBER_WORDS) + ")\\b");
    private static final Pattern SCALED = Pattern.compile("(?i)(\\d+(?:\\.\\d+)?)\\s*(k|m|bn|thousand|million|billion)\\b");

    /**
     * Every number in the text, in one canonical form so the same fact compares equal however it
     * is written: "two" → 2, "1,200,000" → 1200000, "1.2 million" → 1200000, "40k" → 40000.
     * ("one" is skipped: "one of the..." is rarely a quantity.)
     */
    static Set<String> numbers(String text) {
        Set<String> out = new LinkedHashSet<>();
        if (text == null) return out;
        Matcher w = NUMBER_WORD.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (w.find()) {
            String word = w.group(1).toLowerCase(Locale.ROOT);
            w.appendReplacement(sb, word.equals("one") ? word : String.valueOf(NUMBER_WORDS.indexOf(word)));
        }
        w.appendTail(sb);
        String t = sb.toString().replaceAll("(?<=\\d),(?=\\d{3}\\b)", "");
        Matcher sc = SCALED.matcher(t);
        StringBuilder scaled = new StringBuilder();
        while (sc.find()) {
            double base = Double.parseDouble(sc.group(1));
            double mult = switch (sc.group(2).toLowerCase(Locale.ROOT)) {
                case "k", "thousand" -> 1e3;
                case "m", "million" -> 1e6;
                default -> 1e9;
            };
            sc.appendReplacement(scaled, String.valueOf(Math.round(base * mult)));
        }
        sc.appendTail(scaled);
        Matcher m = NUMBER.matcher(scaled.toString());
        while (m.find()) {
            String n = m.group();
            out.add(n.endsWith(".0") ? n.substring(0, n.length() - 2) : n);
        }
        return out;
    }

    private static String sourceText(Resume r) {
        StringBuilder sb = new StringBuilder();
        if (r.headline() != null) sb.append(r.headline()).append('\n');
        sb.append(String.join(", ", r.skills())).append('\n');
        for (Experience e : r.experiences()) {
            sb.append(e.title()).append(" at ").append(e.company()).append(' ')
                    .append(e.startDate()).append(' ').append(e.endDate()).append('\n');
            e.bullets().forEach(b -> sb.append(b).append('\n'));
        }
        r.education().forEach(ed -> sb.append(ed.degree()).append(' ').append(ed.field()).append(' ')
                .append(ed.institution()).append(' ').append(ed.graduationYear()).append('\n'));
        return sb.toString();
    }

    private static Set<String> lowerWords(String text) {
        Set<String> out = new HashSet<>();
        for (String w : text.toLowerCase(Locale.ROOT).split("[^a-z0-9+#]+")) {
            if (!w.isBlank()) out.add(w);
        }
        return out;
    }

    private static int wordCount(String text) {
        return text.trim().isEmpty() ? 0 : text.trim().split("\\s+").length;
    }

    private static String squash(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String shorten(String s) {
        return s.length() > 60 ? s.substring(0, 57) + "..." : s;
    }
}
