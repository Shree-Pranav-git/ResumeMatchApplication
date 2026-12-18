-- Works on both H2 and PostgreSQL. Only the parsed resume (no name/contact details) is stored,
-- never the uploaded file, and every row has an expiry time.
CREATE TABLE IF NOT EXISTS resumes (
    id            VARCHAR(36) PRIMARY KEY,
    resume_json   TEXT        NOT NULL,
    warnings_json TEXT        NOT NULL,
    created_at    TIMESTAMP   NOT NULL,
    expires_at    TIMESTAMP   NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_resumes_expires_at ON resumes (expires_at);
