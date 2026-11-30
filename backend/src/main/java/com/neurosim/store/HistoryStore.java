package com.neurosim.store;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.neurosim.persona.Persona;
import com.neurosim.persona.SemanticLinker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Local memory of the lab, in SQLite: saved personas (including "kept" what-ifs), every run's request and summary
 * (seeds make a replay identical), narrations (slow to generate, so worth keeping) and learned associations.
 * Never stores more than the user typed or the simulator produced; nothing leaves the machine.
 */
@Service
public class HistoryStore {
    private static final Logger log = LoggerFactory.getLogger(HistoryStore.class);
    private final JdbcTemplate db;
    private final ObjectMapper json = new ObjectMapper();

    public HistoryStore(JdbcTemplate db) {
        this.db = db;
        db.execute("""
                CREATE TABLE IF NOT EXISTS personas (
                  id TEXT PRIMARY KEY, base_id TEXT, name TEXT NOT NULL, note TEXT,
                  json TEXT NOT NULL, created_at TEXT NOT NULL, updated_at TEXT NOT NULL)""");
        db.execute("""
                CREATE TABLE IF NOT EXISTS runs (
                  id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, persona_id TEXT, persona_name TEXT,
                  title TEXT, request_json TEXT NOT NULL, summary_json TEXT NOT NULL, created_at TEXT NOT NULL)""");
        db.execute("CREATE INDEX IF NOT EXISTS runs_by_persona ON runs(persona_id, id DESC)");
        db.execute("""
                CREATE TABLE IF NOT EXISTS narrations (
                  id INTEGER PRIMARY KEY AUTOINCREMENT, run_id INTEGER REFERENCES runs(id) ON DELETE CASCADE,
                  part TEXT, text TEXT NOT NULL, model TEXT, created_at TEXT NOT NULL)""");
        db.execute("""
                CREATE TABLE IF NOT EXISTS learned_links (
                  cache_key TEXT PRIMARY KEY, persona_id TEXT, links_json TEXT NOT NULL, created_at TEXT NOT NULL)""");
    }

    // ---------------------------------------------------------------- runs

    public long recordRun(String kind, Persona p, String title, Object request, Object summary) {
        try {
            String req = json.writeValueAsString(request), sum = json.writeValueAsString(summary);
            GeneratedKeyHolder key = new GeneratedKeyHolder();
            db.update(c -> {
                PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO runs(kind, persona_id, persona_name, title, request_json, summary_json, created_at) VALUES (?,?,?,?,?,?,?)",
                        Statement.RETURN_GENERATED_KEYS);
                ps.setString(1, kind); ps.setString(2, p.id()); ps.setString(3, p.name()); ps.setString(4, title);
                ps.setString(5, req); ps.setString(6, sum); ps.setString(7, Instant.now().toString());
                return ps;
            }, key);
            return key.getKey() == null ? -1 : key.getKey().longValue();
        } catch (Exception e) {
            log.warn("could not record a {} run: {}", kind, e.getMessage());     // history must never break a run
            return -1;
        }
    }

    public List<Map<String, Object>> listRuns(String personaId, String kind, int limit) {
        StringBuilder sql = new StringBuilder("SELECT r.id, r.kind, r.persona_id, r.persona_name, r.title, r.summary_json, r.created_at, "
                + "(SELECT COUNT(*) FROM narrations n WHERE n.run_id = r.id) AS narrations FROM runs r WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (personaId != null && !personaId.isBlank()) { sql.append(" AND r.persona_id = ?"); args.add(personaId); }
        if (kind != null && !kind.isBlank()) { sql.append(" AND r.kind = ?"); args.add(kind); }
        sql.append(" ORDER BY r.id DESC LIMIT ?"); args.add(Math.max(1, Math.min(500, limit)));
        return db.query(sql.toString(), (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getLong("id")); m.put("kind", rs.getString("kind")); m.put("personaId", rs.getString("persona_id"));
            m.put("personaName", rs.getString("persona_name")); m.put("title", rs.getString("title"));
            m.put("summary", read(rs.getString("summary_json"))); m.put("createdAt", rs.getString("created_at"));
            m.put("narrations", rs.getInt("narrations"));
            return m;
        }, args.toArray());
    }

    public Map<String, Object> getRun(long id) {
        List<Map<String, Object>> rows = db.query("SELECT * FROM runs WHERE id = ?", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getLong("id")); m.put("kind", rs.getString("kind")); m.put("personaId", rs.getString("persona_id"));
            m.put("personaName", rs.getString("persona_name")); m.put("title", rs.getString("title"));
            m.put("request", read(rs.getString("request_json"))); m.put("summary", read(rs.getString("summary_json")));
            m.put("createdAt", rs.getString("created_at"));
            return m;
        }, id);
        if (rows.isEmpty()) return null;
        Map<String, Object> run = rows.get(0);
        run.put("narrations", db.queryForList("SELECT id, part, text, model, created_at AS createdAt FROM narrations WHERE run_id = ? ORDER BY id", id));
        return run;
    }

    public boolean deleteRun(long id) { return db.update("DELETE FROM runs WHERE id = ?", id) > 0; }

    public int clearRuns(String personaId) {
        return personaId == null ? db.update("DELETE FROM runs") : db.update("DELETE FROM runs WHERE persona_id = ?", personaId);
    }

    public void recordNarration(long runId, String part, String text, String model) {
        try {
            Integer n = db.queryForObject("SELECT COUNT(*) FROM runs WHERE id = ?", Integer.class, runId);
            if (n == null || n == 0) return;
            db.update("INSERT INTO narrations(run_id, part, text, model, created_at) VALUES (?,?,?,?,?)", runId, part, text, model, Instant.now().toString());
        } catch (Exception e) { log.warn("could not store a narration: {}", e.getMessage()); }
    }

    // ---------------------------------------------------------------- saved personas

    /** Save a persona version; returns it with its new id ("saved-…"). */
    public Persona savePersona(Persona p, String baseId, String note) {
        String now = Instant.now().toString();
        Long next = db.queryForObject("SELECT COALESCE(MAX(CAST(SUBSTR(id, 7) AS INTEGER)), 0) + 1 FROM personas WHERE id LIKE 'saved-%'", Long.class);
        String id = "saved-" + (next == null ? 1 : next);
        Persona withId = withId(p, id);
        db.update("INSERT INTO personas(id, base_id, name, note, json, created_at, updated_at) VALUES (?,?,?,?,?,?,?)",
                id, baseId, p.name(), note, write(withId), now, now);
        return withId;
    }

    public Persona getPersona(String id) {
        List<String> rows = db.queryForList("SELECT json FROM personas WHERE id = ?", String.class, id);
        if (rows.isEmpty()) return null;
        try { return json.readValue(rows.get(0), Persona.class); } catch (JsonProcessingException e) { return null; }
    }

    public List<Map<String, Object>> listPersonas() {
        return db.query("SELECT id, base_id, name, note, json, created_at FROM personas ORDER BY created_at DESC", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getString("id")); m.put("baseId", rs.getString("base_id")); m.put("name", rs.getString("name"));
            m.put("note", rs.getString("note")); m.put("createdAt", rs.getString("created_at"));
            try { m.put("persona", json.readValue(rs.getString("json"), Persona.class)); } catch (JsonProcessingException e) { m.put("persona", null); }
            return m;
        });
    }

    public boolean deletePersona(String id) { return db.update("DELETE FROM personas WHERE id = ?", id) > 0; }

    // ---------------------------------------------------------------- learned associations cache

    public List<SemanticLinker.Learned> learnedLinks(String key) {
        List<String> rows = db.queryForList("SELECT links_json FROM learned_links WHERE cache_key = ?", String.class, key);
        if (rows.isEmpty()) return null;
        try { return json.readValue(rows.get(0), new TypeReference<List<SemanticLinker.Learned>>() {}); } catch (JsonProcessingException e) { return null; }
    }

    public void saveLearnedLinks(String key, String personaId, List<SemanticLinker.Learned> links) {
        try {
            db.update("INSERT OR REPLACE INTO learned_links(cache_key, persona_id, links_json, created_at) VALUES (?,?,?,?)",
                    key, personaId, json.writeValueAsString(links), Instant.now().toString());
        } catch (Exception e) { log.warn("could not cache learned links: {}", e.getMessage()); }
    }

    public Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("runs", db.queryForObject("SELECT COUNT(*) FROM runs", Long.class));
        m.put("savedPersonas", db.queryForObject("SELECT COUNT(*) FROM personas", Long.class));
        m.put("narrations", db.queryForObject("SELECT COUNT(*) FROM narrations", Long.class));
        m.put("learnedLinkSets", db.queryForObject("SELECT COUNT(*) FROM learned_links", Long.class));
        return m;
    }

    // ----------------------------------------------------------------

    private Persona withId(Persona p, String id) {
        Map<String, Object> m = json.convertValue(p, new TypeReference<Map<String, Object>>() {});
        m.put("id", id);
        return json.convertValue(m, Persona.class);
    }

    private Object read(String s) {
        try { return s == null ? null : json.readValue(s, Object.class); } catch (JsonProcessingException e) { return null; }
    }

    private String write(Object o) {
        try { return json.writeValueAsString(o); } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
}
