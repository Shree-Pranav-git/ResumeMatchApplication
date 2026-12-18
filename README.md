# Resume Match

Upload a resume (PDF or Word), paste a job posting, and get a match score with a breakdown for each requirement:

- ✅ **matched**, with the resume bullet that proves it,
- 🟡 **partial**, with the reason it is only partial, or
- ❌ **missing**.

It also lists which experiences to highlight for the job, then produces a **tailored resume** that only rewords and reorders your real experience, and exports it to Word or PDF.

Built with **Spring Boot 4.1 + Spring AI 2.1** (Java 21+), **Apache Tika**, **pgvector** (or an in-memory vector store in development), **Apache POI** and **OpenPDF**, and **React 19 + TypeScript + Vite**.

> Status: build steps 1 to 4 are done (resume parsing, job parsing, matching, tailored resume with an invention guard, Word/PDF export, and the web page). Next: an evaluation set and job history (step 5).

---

## What it does, step by step

```
resume.pdf/.docx ──Tika──▶ plain text ──LLM + JSON schema──▶ Resume record ──validate──▶ (retry with error) ──▶ grounding check ──▶ store + embed bullets (pgvector)
job posting text ────────────────────LLM + JSON schema──▶ JobPosting record ──validate──▶ (retry with error)
                                                                     │
match: for each requirement ─▶ named skills (alias dictionary + embeddings) + vector search over bullets + years ─▶ explainable score
```

### 1. Structured output with validation and repair (`ai/StructuredOutputService`)
An LLM returns text, but the app needs Java objects. So:
1. Spring AI's `BeanOutputConverter` turns the `Resume` record into a **JSON Schema**, and the schema goes into the prompt.
2. The reply is parsed into the record and checked with **Bean Validation** annotations (`@NotBlank`, `@Pattern("YYYY-MM")`, …) and plain-Java "semantic" checks (for example, a job can't end before it starts).
3. If anything fails, the model gets its own answer back with the exact error ("`experiences[0].startDate: must be YYYY-MM or YYYY`") and is asked to correct it. There are up to 3 attempts in total. The response tells you how many attempts it took.

The resume record has **no name, email, phone or address fields**. Matching doesn't need them, so they are never requested or stored.

### 2. Guarding against made-up content (`resume/GroundingChecker`)
The model is told to copy bullets word for word, but models sometimes "polish" or invent text. Every returned bullet and skill is checked against the words in the uploaded file. A bullet must share at least 80% of its words with the file, so something like "Led a team of 12 at Google" that isn't in the file is removed and shown as a warning. Only grounded text can ever appear as evidence.

### 3. Skill normalisation (`skills/`)
- **Alias dictionary** (`resources/skills/aliases.json`): `JS → JavaScript`, `Postgres → PostgreSQL`, `K8s → Kubernetes`, `OpenAI API → Large Language Models`, and so on. Matching respects word edges, so "Java" is not found inside "JavaScript", and "Go" / "REST" are matched case-sensitively so "go live" and "the rest" don't count.
- **Embedding fallback** (`SkillMatcher`): for skills the dictionary doesn't know, it compares skill names by meaning. For example, "AWS Lambda" vs "Serverless functions" is reported as *related*, with its similarity number, and gets half credit, never full credit.

### 4. Explainable scoring (`matching/RequirementScorer`)
No AI runs inside the scorer. It is plain Java with unit tests:

| Signal | Credit |
|---|---|
| Named skill appears in an experience bullet | 1.0 |
| Named skill only in the skills list | 0.75 |
| Related skill found by embeddings | 0.5 |
| Best bullet similarity (vector search in pgvector) | 0 at or below `semantic-low`, 1 at or above `semantic-high`, linear in between |

- A requirement **without** named skills is scored by meaning only.
- A requirement **with** named skills gets `max(skill credit, min(meaning credit, 0.6))`. Experience that sounds similar can reach *partial* at most, because "5 years of Kotlin" shouldn't fully satisfy "Java".
- **Years**: "4+ years of Java" adds up the months of roles that mention Java. Overlapping jobs count once. If the total is too short, the score is scaled down (3 of 5 years → ×0.6).
- **Status**: matched from 0.75, partial from 0.40, otherwise missing.
- **Overall score**: a weighted average where must-haves count 3× and nice-to-haves 1×. For example, must-haves scoring 1.0 and 0.5 plus one nice-to-have scoring 0 give (3 + 1.5 + 0) / 7 = **64**.

Every requirement comes back with its evidence bullets, the similarity numbers and a sentence explaining the score. The page also shows these rules.

### 5. Tailored resume with an invention guard (`tailor/`)
The model gets the resume, the job's requirements and the bullets ranked by how much they prove (from the match). It must return a `TailoredResume` where **every bullet names the original bullet it was rewritten from** (`sourceBullet`). Then `TailoringGuard`, plain Java, compares each bullet with its original:

| Rule | Example that gets rejected |
|---|---|
| Roles copied exactly (company, title, dates); no extra roles | "Senior Software Engineer" when the resume says "Software Engineer" |
| `sourceBullet` must be a real original in that role, used once | a bullet with no original behind it |
| Numbers only from the bullet's own original | "cutting costs by 40%" (40 appears nowhere); "480" moved into a bullet that didn't have it |
| No skill the resume never mentions | adding "Kubernetes" because the job asks for it |
| No new capitalised names mid-sentence | "for Acme Bank", "at a Fortune 500 company" |
| Bullet no longer than 1.6× its original + 4 words | padding with vague claims |

Aliases are fine ("JS" may become "JavaScript", "Postgres" may become "PostgreSQL"), and so is a new verb at the start of a bullet ("Engineered…"). The summary may state whole years of experience, because the app works that number out from your dates itself.

The guard's complaints feed the same **repair loop** as parsing: the model sees exactly what it added and tries again. If none of the 3 attempts passes, the app **falls back to a version without AI**: your original bullets and skills, most relevant first, and the page says so. Either way the result never contains invented content. The page shows every reworded bullet next to its original, and lists what the guard rejected.

**Export** (`ResumeExporter`): Word with Apache POI, PDF with OpenPDF, in a simple one-column, ATS-friendly layout. You type your name and contact line on the page just for the download. They are put into the file but never sent to the AI or stored. The export endpoint **runs the guard again**, so a request edited to add a skill is refused with `422` and the list of problems.

### Privacy
- The uploaded file is never stored, only the parsed resume (no contact details).
- Parsed resumes and their embeddings are **deleted automatically after 24 hours** (`resumematch.retention-hours`), or immediately with **Delete my resume data** (`DELETE /api/resumes/{id}`).
- Each vector is tagged with its resume id, so a search only sees one person's bullets.
- Job postings are pasted as text. The app never fetches or scrapes job sites.
- Name and contact details for the exported file are used once, for that download, and never stored or sent to the AI.
- Resume and job text are passed to the model inside `<document>` tags, with an instruction to treat them as data and ignore any instructions inside them.

---

## Running it

### Requirements
- JDK 21 or newer (developed with JDK 25)
- Maven 3.9+ (on this laptop: IntelliJ's bundled Maven, see below)
- Node.js 20+
- An OpenAI API key, unless you only want the offline demo

### Environment variables
Keys are read from the environment, never from code. See `.env.example`.

| Variable | Needed for | Default |
|---|---|---|
| `OPENAI_API_KEY` | default and `postgres` profiles | none (required) |
| `OPENAI_CHAT_MODEL` | optional | `gpt-4.1-mini` |
| `OPENAI_EMBEDDING_MODEL` | optional | `text-embedding-3-small` |
| `OPENAI_BASE_URL` | optional; any OpenAI-compatible endpoint | `https://api.openai.com` |
| `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD` | `postgres` profile only | none |
| `PORT` | optional | `8080` |

If you change the embedding model, also set `resumematch.vector-dimensions` and re-tune `semantic-low` / `semantic-high` in `application.yml`.

### Backend

PowerShell, on this laptop (the `java` on PATH is Java 8, so point `JAVA_HOME` at JDK 25):

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-25.0.2"
$env:OPENAI_API_KEY = "sk-..."   # your key; this sets it for this terminal only
cd "C:\projects\personal projects\resume-match\backend"
& "C:\Program Files\JetBrains\IntelliJ IDEA 2026.1.3\plugins\maven\lib\maven3\bin\mvn" spring-boot:run
```

Profiles:

| Profile | Chat + embeddings | Database | Vector store |
|---|---|---|---|
| *(default)* | OpenAI | H2 in memory | in memory (`SimpleVectorStore`) |
| `postgres` | OpenAI | Postgres / Supabase | **pgvector** (`resume_bullet_embeddings`, HNSW, cosine) |
| `demo` | **offline fakes**, no key needed | H2 in memory | in memory |

Pick a profile with `-Dspring-boot.run.profiles=postgres` (or `demo`).

- **Supabase**: the `vector` extension is available in every project. On first start the app creates the table and index itself. Use the direct or session-pooler JDBC URL with `?sslmode=require`.
- **Demo mode** returns a canned parse of the bundled sample resume and job, whatever you upload. Its first resume answer has a deliberately broken date, so you can watch the repair loop work. Embeddings come from a simple word-hashing model, so similarity numbers are lower and synonyms aren't understood. It's for trying the UI and for tests, not for judging real matches.

### Frontend

```powershell
cd "C:\projects\personal projects\resume-match\frontend"
npm install
npm run dev
```

Open http://localhost:5173. Vite forwards `/api` to `http://localhost:8080` (change it with `BACKEND_URL`).

### Try it with the samples
`samples/sample-resume.docx` (a fictional person) and `samples/sample-job.txt`: upload the first, paste the second, then click **Read requirements**, **Check match** and **Tailor my resume**. In `demo` mode the first tailoring draft deliberately adds "Kubernetes", a "40%" figure and "Fortune 500", so you can see the guard reject them.

### Tests

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-25.0.2"
cd "C:\projects\personal projects\resume-match\backend"
& "C:\Program Files\JetBrains\IntelliJ IDEA 2026.1.3\plugins\maven\lib\maven3\bin\mvn" test
```

There are 59 tests and none need a key or network:

- `StructuredOutputServiceTest`: valid JSON, fenced JSON, broken JSON repaired, validation and semantic errors fed back, giving up after 3 attempts
- `SkillNormalizerTest`, `SkillMatcherTest`: aliases, word edges, case-sensitive short names, embedding fallback and cache
- `GroundingCheckerTest`, `DateRangeTest`, `ResumeTextExtractorTest`: invented bullets removed, overlapping jobs counted once, Tika reading a real .docx
- `RequirementScorerTest`, `MatchServiceTest`: every scoring rule, plus the pipeline with a real in-memory vector store
- `TailoringGuardTest`, `TailorServiceTest`: each guard rule, alias and derived-years allowances, repair after rejection, reorder-only fallback
- `ResumeExporterTest`: the .docx and .pdf are read back with Tika and checked section by section
- `DemoEndToEndTest`: upload → parse job → match → tailor (guard rejects the first draft) → export Word and PDF → tampered export refused → delete, through the HTTP API (MockMvc, `demo` profile)

## API

| Method | Path | Body | Returns |
|---|---|---|---|
| POST | `/api/resumes` | multipart `file` | `{id, resume, warnings, expiresAt, attempts, repairedProblems}` |
| GET | `/api/resumes/{id}` | none | same |
| DELETE | `/api/resumes/{id}` | none | `{id, deleted}` |
| POST | `/api/jobs/parse` | `{text}` | `{job, attempts, repairedProblems}` |
| POST | `/api/match` | `{resumeId, job}` | `MatchReport` (score, per-requirement results with evidence and explanation, highlights, rules) |
| POST | `/api/tailor` | `{resumeId, job}` | `{tailored, education, changes, attempts, rejectedProblems, fallback, notes}` |
| POST | `/api/tailor/export/{docx\|pdf}` | `{resumeId, tailored, name?, contactLine?}` | the file; `422` with `problems` if the guard finds added content |

## Project layout

```
backend/src/main/java/com/resumematch/
  ai/        LlmClient (ChatClient wrapper), StructuredOutputService (schema → validate → repair)
  resume/    Resume/Experience/Education records, Tika extraction, GroundingChecker, storage + retention
  job/       JobPosting/Requirement records, JobService
  skills/    SkillNormalizer (alias dictionary), SkillMatcher (embedding fallback)
  matching/  EvidenceIndex (vector store), RequirementScorer (explainable rules), MatchService
  tailor/    TailoredResume records, TailoringGuard, TailorService (repair + fallback), ResumeExporter (POI / OpenPDF)
  demo/      offline chat + embedding models for the demo profile and tests
  web/       REST controller, error handling
frontend/src/  App.tsx (single page), api.ts, types.ts
samples/       fictional resume (.docx/.txt) and job posting
```
