import type { JobPosting, JobResponse, MatchReport, ResumeResponse, TailoredResume, TailorResult } from './types';

async function send(url: string, init: RequestInit): Promise<Response> {
  const res = await fetch(url, init);
  if (!res.ok) {
    let message = `Request failed (${res.status})`;
    try {
      const body = await res.json();
      message = body.detail ?? message;
    } catch {
      /* not JSON */
    }
    throw new Error(message);
  }
  return res;
}

async function call<T>(url: string, init: RequestInit): Promise<T> {
  return (await send(url, init)).json() as Promise<T>;
}

export function uploadResume(file: File): Promise<ResumeResponse> {
  const form = new FormData();
  form.append('file', file);
  return call('/api/resumes', { method: 'POST', body: form });
}

export function deleteResume(id: string): Promise<{ deleted: boolean }> {
  return call(`/api/resumes/${encodeURIComponent(id)}`, { method: 'DELETE' });
}

export function parseJob(text: string): Promise<JobResponse> {
  return call('/api/jobs/parse', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ text }),
  });
}

export function match(resumeId: string, job: JobPosting): Promise<MatchReport> {
  return call('/api/match', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ resumeId, job }),
  });
}

export function tailor(resumeId: string, job: JobPosting): Promise<TailorResult> {
  return call('/api/tailor', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ resumeId, job }),
  });
}

/** Downloads the tailored resume. Name and contact line go into the file only; the server does not store them. */
export async function exportResume(
  format: 'docx' | 'pdf',
  resumeId: string,
  tailored: TailoredResume,
  name: string,
  contactLine: string,
): Promise<void> {
  const res = await send(`/api/tailor/export/${format}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ resumeId, tailored, name, contactLine }),
  });
  const url = URL.createObjectURL(await res.blob());
  const a = document.createElement('a');
  a.href = url;
  a.download = `tailored-resume.${format}`;
  a.click();
  URL.revokeObjectURL(url);
}
