package com.resumematch.matching;

/** One resume bullet, with where it came from, so evidence can say "Acme Corp — Backend Engineer". */
public record Bullet(String text, String company, String title, int experienceIndex) {

    public String source() {
        return title + " at " + company;
    }
}
