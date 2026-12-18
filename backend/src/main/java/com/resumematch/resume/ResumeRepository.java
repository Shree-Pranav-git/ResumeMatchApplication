package com.resumematch.resume;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stores parsed resumes as JSON in one table (H2 in dev, Postgres/Supabase in prod). Each row
 * has an expiry time; {@link ResumeService#purgeExpired()} deletes old rows automatically.
 */
@Repository
public class ResumeRepository {

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public ResumeRepository(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public void save(StoredResume r) {
        jdbc.update("INSERT INTO resumes (id, resume_json, warnings_json, created_at, expires_at) VALUES (?, ?, ?, ?, ?)",
                r.id(), json.writeValueAsString(r.resume()), json.writeValueAsString(r.warnings()),
                Timestamp.from(r.createdAt()), Timestamp.from(r.expiresAt()));
    }

    public Optional<StoredResume> find(String id) {
        return jdbc.query("SELECT id, resume_json, warnings_json, created_at, expires_at FROM resumes WHERE id = ? AND expires_at > ?",
                (rs, n) -> new StoredResume(
                        rs.getString("id"),
                        json.readValue(rs.getString("resume_json"), Resume.class),
                        json.readValue(rs.getString("warnings_json"), new TypeReference<List<String>>() { }),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("expires_at").toInstant()),
                id, Timestamp.from(Instant.now())).stream().findFirst();
    }

    public boolean delete(String id) {
        return jdbc.update("DELETE FROM resumes WHERE id = ?", id) > 0;
    }

    public List<String> findExpiredIds(Instant now) {
        return jdbc.queryForList("SELECT id FROM resumes WHERE expires_at <= ?", String.class, Timestamp.from(now));
    }
}
