// Mirrors the Java records returned by the backend.

export interface Experience {
  title: string;
  company: string;
  startDate: string;
  endDate: string;
  bullets: string[];
}

export interface Education {
  institution: string;
  degree: string | null;
  field: string | null;
  graduationYear: string | null;
}

export interface Resume {
  headline: string | null;
  skills: string[];
  experiences: Experience[];
  education: Education[];
}

export interface ResumeResponse {
  id: string;
  resume: Resume;
  warnings: string[];
  expiresAt: string;
  attempts: number;
  repairedProblems: string[];
}

export type Priority = 'MUST_HAVE' | 'NICE_TO_HAVE';

export interface Requirement {
  text: string;
  priority: Priority;
  category: string;
  skills: string[];
  minYears: number | null;
}

export interface JobPosting {
  title: string | null;
  company: string | null;
  requirements: Requirement[];
  responsibilities: string[];
}

export interface JobResponse {
  job: JobPosting;
  attempts: number;
  repairedProblems: string[];
}

export type Status = 'MATCHED' | 'PARTIAL' | 'MISSING';

export interface Evidence {
  text: string;
  source: string | null;
  reason: string;
  similarity: number | null;
  strength: number;
}

export interface RequirementResult {
  requirement: Requirement;
  status: Status;
  score: number;
  bestSimilarity: number | null;
  yearsFound: number | null;
  evidence: Evidence[];
  explanation: string;
}

export interface MatchReport {
  score: number;
  summary: string;
  matched: number;
  partial: number;
  missing: number;
  missingMustHaves: string[];
  missingSkills: string[];
  requirements: RequirementResult[];
  highlights: { text: string; source: string; supports: string[] }[];
  rules: {
    semanticLow: number;
    semanticHigh: number;
    mustHaveWeight: number;
    niceToHaveWeight: number;
    matchedAt: number;
    partialAt: number;
  };
}

export interface TailoredBullet {
  text: string;
  sourceBullet: string;
}

export interface TailoredExperience {
  title: string;
  company: string;
  startDate: string;
  endDate: string;
  bullets: TailoredBullet[];
}

export interface TailoredResume {
  headline: string | null;
  summary: string | null;
  skills: string[];
  experiences: TailoredExperience[];
}

export interface TailorResult {
  tailored: TailoredResume;
  education: Education[];
  changes: { company: string; original: string; tailored: string; reworded: boolean }[];
  attempts: number;
  rejectedProblems: string[];
  fallback: boolean;
  notes: string[];
}
