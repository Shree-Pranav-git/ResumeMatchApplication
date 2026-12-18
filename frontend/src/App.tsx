import { useState } from 'react';
import { deleteResume, exportResume, match, parseJob, tailor, uploadResume } from './api';
import type { JobResponse, MatchReport, RequirementResult, ResumeResponse, TailorResult } from './types';

const STATUS_ICON = { MATCHED: '✅', PARTIAL: '🟡', MISSING: '❌' } as const;

export default function App() {
  const [resume, setResume] = useState<ResumeResponse | null>(null);
  const [jobText, setJobText] = useState('');
  const [job, setJob] = useState<JobResponse | null>(null);
  const [report, setReport] = useState<MatchReport | null>(null);
  const [tailored, setTailored] = useState<TailorResult | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function run<T>(label: string, fn: () => Promise<T>): Promise<T | undefined> {
    setBusy(label);
    setError(null);
    try {
      return await fn();
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(null);
    }
  }

  async function onFile(file: File | undefined) {
    if (!file) return;
    setReport(null);
    setTailored(null);
    const r = await run('Reading your resume…', () => uploadResume(file));
    if (r) setResume(r);
  }

  async function onDelete() {
    if (!resume) return;
    const r = await run('Deleting…', () => deleteResume(resume.id));
    if (r) {
      setResume(null);
      setReport(null);
      setTailored(null);
    }
  }

  async function onParseJob() {
    setReport(null);
    setTailored(null);
    const r = await run('Reading the job posting…', () => parseJob(jobText));
    if (r) setJob(r);
  }

  async function onMatch() {
    if (!resume || !job) return;
    const r = await run('Matching…', () => match(resume.id, job.job));
    if (r) setReport(r);
  }

  async function onTailor() {
    if (!resume || !job) return;
    const r = await run('Tailoring your resume…', () => tailor(resume.id, job.job));
    if (r) setTailored(r);
  }

  return (
    <main>
      <header>
        <h1>Resume Match</h1>
        <p className="muted">
          Upload your resume, paste a job posting, and see which requirements your experience proves.
        </p>
      </header>

      {error && <div className="error" role="alert">{error}</div>}
      {busy && <div className="busy">{busy}</div>}

      <div className="columns">
        <section className="card">
          <h2>1. Your resume</h2>
          {!resume ? (
            <>
              <input
                type="file"
                accept=".pdf,.docx,.doc"
                disabled={!!busy}
                onChange={(e) => onFile(e.target.files?.[0])}
              />
              <p className="muted small">
                PDF or Word, up to 5 MB. We keep only the parsed text (no name or contact details) and delete it
                automatically after 24 hours, or right away with the Delete button.
              </p>
            </>
          ) : (
            <ResumeSummary resume={resume} onDelete={onDelete} disabled={!!busy} />
          )}
        </section>

        <section className="card">
          <h2>2. Job posting</h2>
          <textarea
            value={jobText}
            onChange={(e) => setJobText(e.target.value)}
            placeholder="Paste the full job posting text here"
            rows={10}
          />
          <button onClick={onParseJob} disabled={!!busy || jobText.trim().length < 80}>
            Read requirements
          </button>
          {job && <JobSummary job={job} />}
        </section>
      </div>

      <section className="card center">
        <button className="primary" onClick={onMatch} disabled={!!busy || !resume || !job}>
          3. Check match
        </button>
      </section>

      {report && <Report report={report} />}

      {report && resume && (
        <section className="card center">
          <button className="primary" onClick={onTailor} disabled={!!busy}>
            4. Tailor my resume for this job
          </button>
          <p className="muted small">Rewords and reorders your real experience only. Nothing is added.</p>
        </section>
      )}

      {tailored && resume && (
        <Tailored result={tailored} resumeId={resume.id} busy={!!busy} run={run} />
      )}
    </main>
  );
}

function ResumeSummary({ resume, onDelete, disabled }: { resume: ResumeResponse; onDelete: () => void; disabled: boolean }) {
  const r = resume.resume;
  const bullets = r.experiences.reduce((n, e) => n + e.bullets.length, 0);
  return (
    <div>
      <p>
        <strong>{r.headline ?? 'Resume'}</strong>: {r.experiences.length} roles, {bullets} bullets, {r.skills.length} skills
      </p>
      <p className="chips">{r.skills.map((s) => <span key={s} className="chip">{s}</span>)}</p>
      <AttemptNote attempts={resume.attempts} problems={resume.repairedProblems} />
      {resume.warnings.length > 0 && (
        <ul className="warnings">
          {resume.warnings.map((w) => <li key={w}>⚠️ {w}</li>)}
        </ul>
      )}
      <details>
        <summary>Show parsed experience</summary>
        {r.experiences.map((e, i) => (
          <div key={i} className="exp">
            <strong>{e.title}</strong>, {e.company} <span className="muted">({e.startDate} to {e.endDate})</span>
            <ul>{e.bullets.map((b) => <li key={b}>{b}</li>)}</ul>
          </div>
        ))}
      </details>
      <button className="danger" onClick={onDelete} disabled={disabled}>Delete my resume data</button>
    </div>
  );
}

function JobSummary({ job }: { job: JobResponse }) {
  const must = job.job.requirements.filter((r) => r.priority === 'MUST_HAVE');
  const nice = job.job.requirements.filter((r) => r.priority === 'NICE_TO_HAVE');
  return (
    <div className="job">
      <p><strong>{job.job.title ?? 'Job'}</strong>{job.job.company ? ` at ${job.job.company}` : ''}</p>
      <AttemptNote attempts={job.attempts} problems={job.repairedProblems} />
      <p className="small">Must have ({must.length})</p>
      <ul className="small">{must.map((r) => <li key={r.text}>{r.text}</li>)}</ul>
      <p className="small">Nice to have ({nice.length})</p>
      <ul className="small">{nice.map((r) => <li key={r.text}>{r.text}</li>)}</ul>
    </div>
  );
}

function AttemptNote({ attempts, problems }: { attempts: number; problems: string[] }) {
  if (attempts <= 1) return null;
  return (
    <p className="muted small" title={problems.join('\n')}>
      🔁 The AI's first answer failed validation and was repaired (attempt {attempts}): {problems[0]}
    </p>
  );
}

function Report({ report }: { report: MatchReport }) {
  const band = report.score >= 75 ? 'good' : report.score >= 50 ? 'ok' : 'low';
  return (
    <section className="card">
      <div className="score-row">
        <div className={`score ${band}`}>{report.score}</div>
        <div>
          <p><strong>{report.summary}</strong></p>
          <p className="muted">
            ✅ {report.matched} matched · 🟡 {report.partial} partial · ❌ {report.missing} missing
          </p>
          {report.missingSkills.length > 0 && (
            <p>Must-have skills not on your resume: <strong>{report.missingSkills.join(', ')}</strong></p>
          )}
        </div>
      </div>

      <h3>Requirement by requirement</h3>
      <ul className="reqs">
        {report.requirements.map((r, i) => <RequirementRow key={i} r={r} />)}
      </ul>

      {report.highlights.length > 0 && (
        <>
          <h3>Experience to highlight for this job</h3>
          <ol className="highlights">
            {report.highlights.map((h) => (
              <li key={h.text}>
                “{h.text}” <span className="muted">({h.source})</span>
                <div className="muted small">Supports: {h.supports.join('; ')}</div>
              </li>
            ))}
          </ol>
        </>
      )}

      <details className="small">
        <summary>How the score is calculated</summary>
        <p>
          Each requirement scores 0 to 1. Named skills count 1.0 if a bullet shows them, 0.75 if only in your skills list,
          0.5 if a related skill is found by embeddings. Meaning similarity counts nothing at or below{' '}
          {report.rules.semanticLow} and full marks from {report.rules.semanticHigh}. When a requirement names a skill you
          don't have, similar-sounding experience can reach a partial match at most. Too few years scales the score down.
          Matched from {report.rules.matchedAt}, partial from {report.rules.partialAt}. The total is a weighted average where
          must-haves count {report.rules.mustHaveWeight}× and nice-to-haves {report.rules.niceToHaveWeight}×.
        </p>
      </details>
    </section>
  );
}

function RequirementRow({ r }: { r: RequirementResult }) {
  return (
    <li className={`req ${r.status.toLowerCase()}`}>
      <div className="req-head">
        <span className="icon">{STATUS_ICON[r.status]}</span>
        <span className="req-text">{r.requirement.text}</span>
        <span className={`tag ${r.requirement.priority === 'MUST_HAVE' ? 'must' : 'nice'}`}>
          {r.requirement.priority === 'MUST_HAVE' ? 'must have' : 'nice to have'}
        </span>
        <span className="req-score">{Math.round(r.score * 100)}%</span>
      </div>
      {r.evidence.length > 0 && (
        <ul className="evidence">
          {r.evidence.map((e) => (
            <li key={e.text}>
              “{e.text}”
              <span className="muted small">
                {' '}· {e.reason}
                {e.similarity != null ? ` · similarity ${e.similarity.toFixed(2)}` : ''}
                {e.source ? ` · ${e.source}` : ''}
              </span>
            </li>
          ))}
        </ul>
      )}
      <p className="muted small why">{r.explanation}</p>
    </li>
  );
}

function Tailored({ result, resumeId, busy, run }: {
  result: TailorResult;
  resumeId: string;
  busy: boolean;
  run: <T>(label: string, fn: () => Promise<T>) => Promise<T | undefined>;
}) {
  const [name, setName] = useState('');
  const [contact, setContact] = useState('');
  const t = result.tailored;
  const changeByTailored = new Map(result.changes.map((c) => [c.tailored, c]));
  const reworded = result.changes.filter((c) => c.reworded).length;

  return (
    <section className="card">
      <h2>Tailored resume</h2>
      <div className={result.fallback ? 'guard fallback' : 'guard'}>
        <strong>🛡️ Invention guard:</strong>{' '}
        {result.fallback
          ? result.notes.join(' ')
          : result.attempts > 1
            ? `rejected ${result.attempts - 1} AI draft${result.attempts > 2 ? 's' : ''} that added content not on your resume; this version passed.`
            : 'the first AI draft passed: nothing was added that is not on your resume.'}
        {result.rejectedProblems.length > 0 && (
          <details className="small">
            <summary>What was rejected</summary>
            <ul>{result.rejectedProblems.flatMap((p) => p.split('; ')).map((p, i) => <li key={i}>{p}</li>)}</ul>
          </details>
        )}
      </div>
      <p className="muted small">{reworded} of {result.changes.length} bullets reworded; the rest kept as written, reordered by relevance.</p>

      {t.headline && <p><strong>{t.headline}</strong></p>}
      {t.summary && <p>{t.summary}</p>}
      <p className="chips">{t.skills.map((s) => <span key={s} className="chip">{s}</span>)}</p>

      {t.experiences.map((e) => (
        <div key={e.company + e.startDate} className="exp">
          <strong>{e.title}</strong>, {e.company} <span className="muted">({e.startDate} to {e.endDate})</span>
          <ul>
            {e.bullets.map((b) => {
              const c = changeByTailored.get(b.text);
              return (
                <li key={b.text}>
                  {b.text}
                  {c?.reworded && <div className="was small">was: {c.original}</div>}
                </li>
              );
            })}
          </ul>
        </div>
      ))}

      <h3>Download</h3>
      <p className="muted small">Your name and contact details go into the file only. They are not sent to the AI or stored.</p>
      <div className="export">
        <input placeholder="Your name" value={name} onChange={(e) => setName(e.target.value)} maxLength={120} />
        <input placeholder="Email · phone · city · LinkedIn" value={contact} onChange={(e) => setContact(e.target.value)} maxLength={300} />
      </div>
      <button disabled={busy} onClick={() => run('Creating Word file…', () => exportResume('docx', resumeId, t, name, contact))}>
        Download Word (.docx)
      </button>{' '}
      <button disabled={busy} onClick={() => run('Creating PDF…', () => exportResume('pdf', resumeId, t, name, contact))}>
        Download PDF
      </button>
    </section>
  );
}
