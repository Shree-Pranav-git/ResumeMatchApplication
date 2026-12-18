package com.resumematch.eval;

import java.util.List;

import com.resumematch.resume.Resume;

/** Labelled rewrites of single bullets: should the invention guard let each one through? */
public record GuardEvalSet(Resume source, List<Case> cases) {

    public record Case(String sourceBullet, String tailored, boolean shouldPass, String why) {
    }
}
