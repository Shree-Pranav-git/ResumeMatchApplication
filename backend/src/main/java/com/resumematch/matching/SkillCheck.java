package com.resumematch.matching;

/**
 * How one required skill was found in the resume.
 * Example: required "JavaScript", kind IN_BULLET, detail "Built a dashboard in React and JS".
 */
public record SkillCheck(String skill, Kind kind, String detail, String source, Double similarity) {

    public enum Kind {
        /** Named in an experience bullet: the strongest proof, it shows the skill being used. */
        IN_BULLET(1.0),
        /** Only in the skills list: claimed but not shown in use. */
        IN_SKILLS_LIST(0.75),
        /** Not named, but a resume skill is close in meaning (embedding similarity). */
        RELATED(0.5),
        NONE(0.0);

        public final double credit;

        Kind(double credit) {
            this.credit = credit;
        }
    }
}
