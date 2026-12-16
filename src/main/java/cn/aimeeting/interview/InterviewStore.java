package cn.aimeeting.interview;

import static cn.aimeeting.interview.InterviewModels.*;
import cn.aimeeting.ai.AiModels.Evaluation;
import cn.aimeeting.catalog.CatalogModels.Rubric;
import cn.aimeeting.common.ApiException;
import cn.aimeeting.common.Json;
import cn.aimeeting.project.ProjectModels.ProjectContext;
import com.fasterxml.jackson.core.type.TypeReference;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class InterviewStore {
    private final JdbcTemplate jdbc;
    private final Json json;
    private final Clock clock;
    private final InterviewEventBus eventBus;
    public InterviewStore(JdbcTemplate jdbc, Json json, Clock clock, InterviewEventBus eventBus) {
        this.jdbc = jdbc; this.json = json; this.clock = clock; this.eventBus = eventBus;
    }
    JdbcTemplate jdbc() { return jdbc; }
    Json json() { return json; }
    public OffsetDateTime now() { return OffsetDateTime.now(clock); }
    public Session get(String id) { return find(id, false); }
    public Session lock(String id) { return find(id, true); }
    private Session find(String id, boolean lock) {
        return jdbc.query("SELECT * FROM interview_session WHERE id=?" + (lock ? " FOR UPDATE" : ""), this::session, id)
                .stream().findFirst().orElseThrow(ApiException::notFound);
    }
    public Session owned(String id, String userId, boolean lock) {
        var s = find(id, lock);
        if (!s.userId().equals(userId)) throw ApiException.notFound();
        return s;
    }
    public List<Question> questions(String sessionId) { return jdbc.query("SELECT * FROM interview_question WHERE session_id=? ORDER BY ordinal", this::question, sessionId); }
    public Job job(String id) {
        return jdbc.query("SELECT * FROM interview_job WHERE id=?", (rs, n) -> mapJob(rs, n), id).stream().findFirst().orElseThrow(ApiException::notFound);
    }
    List<Job> expiredJobs() {
        // 一次读取过期时的执行令牌，避免将已被接管的新一轮执行判为失败。
        return jdbc.query("SELECT * FROM interview_job WHERE status='RUNNING' AND lease_until<? ORDER BY lease_until LIMIT 20",
                (rs, n) -> mapJob(rs, n), now());
    }
    public void event(String sessionId, String type, Object payload) {
        jdbc.update("INSERT INTO interview_event(session_id,event_type,payload_json,created_at) VALUES (?,?,?,?)", sessionId, type, json.write(payload), now());
        eventBus.publish(sessionId);
    }
    public List<Event> events(String sessionId, long after) {
        return jdbc.query("SELECT id,event_type,payload_json FROM interview_event WHERE session_id=? AND id>? ORDER BY id LIMIT 100",
                (rs, n) -> new Event(rs.getLong(1), rs.getString(2), rs.getString(3)), sessionId, after);
    }
    public void insertQuestion(String id, Session s, String bankId, int ordinal, int mainNumber, String kind,
                               String parentId, String tag, String difficulty, String text, List<Rubric> rubric) {
        insertQuestion(id, s, bankId, ordinal, mainNumber, kind, parentId, tag, difficulty, text, rubric, null);
    }
    public void insertQuestion(String id, Session s, String bankId, int ordinal, int mainNumber, String kind,
                               String parentId, String tag, String difficulty, String text, List<Rubric> rubric, String sourcePath) {
        jdbc.update("INSERT INTO interview_question(id,session_id,bank_id,ordinal,main_number,kind,parent_id,tag,difficulty,question_text,rubric_json,source_path) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                id, s.id(), bankId, ordinal, mainNumber, kind, parentId, tag, difficulty, text, json.write(rubric), sourcePath);
    }
    public Session session(ResultSet rs, int n) throws SQLException {
        String projectJson = rs.getString("project_context_json");
        return new Session(rs.getString("id"), rs.getString("user_id"), rs.getString("title"), json.read(rs.getString("tags_json"), new TypeReference<List<String>>() {}),
                rs.getString("difficulty"), rs.getString("resume_text"), rs.getInt("question_count"), rs.getBoolean("follow_ups"), Status.valueOf(rs.getString("status")),
                rs.getString("ai_mode"), rs.getString("current_job_id"), rs.getString("error_message"), rs.getString("report_json"),
                rs.getString("project_id"), rs.getString("project_name_snapshot"), projectJson == null ? null : json.read(projectJson, ProjectContext.class),
                rs.getObject("created_at", OffsetDateTime.class), rs.getObject("updated_at", OffsetDateTime.class));
    }
    private Question question(ResultSet rs, int n) throws SQLException {
        String evaluation = rs.getString("evaluation_json");
        return new Question(rs.getString("id"), rs.getString("session_id"), rs.getString("bank_id"), rs.getInt("ordinal"), rs.getInt("main_number"),
                rs.getString("kind"), rs.getString("parent_id"), rs.getString("tag"), rs.getString("difficulty"), rs.getString("question_text"),
                json.read(rs.getString("rubric_json"), new TypeReference<List<Rubric>>() {}), rs.getString("answer_text"), rs.getString("submission_id"),
                evaluation == null ? null : json.read(evaluation, Evaluation.class), rs.getString("source_path"));
    }
    private Job mapJob(ResultSet rs, int n) throws SQLException {
        return new Job(rs.getString("id"), rs.getString("session_id"), rs.getString("question_id"), rs.getString("kind"), rs.getString("status"), rs.getString("run_token"), rs.getInt("attempts"));
    }
}
