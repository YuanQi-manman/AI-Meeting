package cn.aimeeting.interview;

import static cn.aimeeting.interview.InterviewModels.*;
import cn.aimeeting.AppProperties;
import cn.aimeeting.ai.InterviewAi;
import cn.aimeeting.catalog.CatalogModels.Page;
import cn.aimeeting.catalog.CatalogService;
import cn.aimeeting.common.ApiException;
import cn.aimeeting.common.Json;
import cn.aimeeting.project.ProjectModels.ProjectContext;
import cn.aimeeting.project.ProjectService;
import jakarta.validation.constraints.*;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class InterviewService {
    public record Create(@Size(max=80) String title, @Size(max=6) List<@NotBlank String> tags,
                         @NotBlank @Pattern(regexp="JUNIOR|MID|SENIOR") String difficulty,
                         @Min(3) @Max(6) int questionCount, boolean followUps,
                         @Size(max=12000) String resume, boolean consentToAi, @Size(max=36) String projectId) {
        public Create(String title, List<String> tags, String difficulty, int questionCount, boolean followUps, String resume, boolean consentToAi) {
            this(title, tags, difficulty, questionCount, followUps, resume, consentToAi, null);
        }
    }
    public record Submit(@NotBlank @Pattern(regexp="[a-fA-F0-9-]{36}") String questionId,
                         @NotBlank @Size(max=8000) String answer,
                         @NotBlank @Pattern(regexp="[a-fA-F0-9-]{36}") String requestId) {}
    private final InterviewStore store;
    private final CatalogService catalog;
    private final TransactionTemplate tx;
    private final AppProperties properties;
    private final Clock clock;
    private final InterviewAi ai;
    private final ProjectService projects;
    private final Json json;
    public InterviewService(InterviewStore store, CatalogService catalog, TransactionTemplate tx, AppProperties properties, Clock clock, InterviewAi ai, ProjectService projects, Json json) {
        this.store = store; this.catalog = catalog; this.tx = tx; this.properties = properties; this.clock = clock; this.ai = ai; this.projects = projects; this.json = json;
    }
    public Detail create(String userId, Create input) {
        String resume = input.resume == null ? "" : input.resume.strip();
        ProjectContext project = input.projectId == null || input.projectId.isBlank() ? null : projects.ownedContext(userId, input.projectId.strip());
        var tags = catalog.resolveTags(input.tags, resume);
        var seeds = catalog.retrieve(tags, input.difficulty, input.questionCount, resume);
        if ("live".equals(ai.mode()) && !input.consentToAi) throw ApiException.badRequest("使用真实模型前，请确认简历与回答将发送至已配置的模型服务");
        String id = UUID.randomUUID().toString();
        tx.executeWithoutResult(status -> {
            // 用户行锁同时保护每日配额和进行中会话上限，避免两个创建请求穿透。
            store.jdbc().queryForObject("SELECT id FROM app_user WHERE id=? FOR UPDATE", String.class, userId);
            int active = store.jdbc().queryForObject("SELECT COUNT(*) FROM interview_session WHERE user_id=? AND status NOT IN ('COMPLETED','CANCELLED')", Integer.class, userId);
            if (active >= properties.maxActiveSessions()) throw ApiException.conflict("进行中的面试已达上限，请先完成或取消已有面试");
            LocalDate date = LocalDate.now(clock);
            var usage = store.jdbc().queryForList("SELECT used FROM daily_usage WHERE user_id=? AND usage_date=?", Integer.class, userId, date);
            int used = usage.isEmpty() ? 0 : usage.getFirst();
            if (used >= properties.dailyQuota()) throw new ApiException(429, "QUOTA_EXCEEDED", "今日面试额度已用完，明天再来练习吧");
            if (usage.isEmpty()) store.jdbc().update("INSERT INTO daily_usage(user_id,usage_date,used) VALUES (?,?,1)", userId, date);
            else store.jdbc().update("UPDATE daily_usage SET used=used+1 WHERE user_id=? AND usage_date=?", userId, date);
            String title = input.title == null || input.title.isBlank() ? "Java 技术模拟面试" : input.title.strip();
            store.jdbc().update("INSERT INTO interview_session(id,user_id,title,tags_json,difficulty,resume_text,question_count,follow_ups,status,ai_mode,project_id,project_name_snapshot,project_context_json,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    id, userId, title, store.json().write(tags), input.difficulty, resume, input.questionCount, input.followUps, "PREPARING", ai.mode(),
                    project == null ? null : input.projectId.strip(), project == null ? null : project.name(), project == null ? null : json.write(project), store.now(), store.now());
            Session session = store.get(id);
            for (int i = 0; i < seeds.size(); i++) {
                var q = seeds.get(i);
                store.insertQuestion(UUID.randomUUID().toString(), session, q.id(), (i + 1) * 10, i + 1, "MAIN", null, q.tag(), q.difficulty(), q.text(), q.rubric());
            }
            enqueue(id, "PREPARE", null, Status.PREPARING);
        });
        return detail(userId, id);
    }
    public Quota quota(String userId) {
        LocalDate date = LocalDate.now(clock);
        var rows = store.jdbc().queryForList("SELECT used FROM daily_usage WHERE user_id=? AND usage_date=?", Integer.class, userId, date);
        int used = rows.isEmpty() ? 0 : rows.getFirst();
        return new Quota(properties.dailyQuota(), used, Math.max(0, properties.dailyQuota() - used), date.plusDays(1).atStartOfDay(clock.getZone()).toOffsetDateTime().toString());
    }
    public Detail detail(String userId, String id) {
        var s = store.owned(id, userId, false);
        var questions = store.questions(id);
        var views = questions.stream().map(q -> new QuestionView(q.id(), q.ordinal(), q.mainNumber(), q.kind(), q.parentId(), q.tag(), q.difficulty(), q.text(), q.answer(), q.evaluation(), q.evaluation() == null ? List.of() : q.rubric(), q.sourcePath())).toList();
        String current = s.status() == Status.ACTIVE ? questions.stream().filter(q -> q.answer() == null).map(Question::id).findFirst().orElse(null) : null;
        long lastEvent = store.jdbc().queryForObject("SELECT COALESCE(MAX(id),0) FROM interview_event WHERE session_id=?", Long.class, id);
        boolean canRetry = s.currentJobId() != null && store.job(s.currentJobId()).status().equals("FAILED") && store.job(s.currentJobId()).attempts() < 3;
        return new Detail(s.id(), s.title(), s.tags(), s.difficulty(), s.questionCount(), s.followUps(), s.status(), s.aiMode(), s.error(), views, current, lastEvent, canRetry, s.projectId(), s.projectName(), s.createdAt(), s.updatedAt());
    }
    public Page<Summary> history(String userId, int page, int size) {
        if (page < 0 || page > 10000 || size < 1 || size > 50) throw ApiException.badRequest("分页参数超出范围");
        long total = store.jdbc().queryForObject("SELECT COUNT(*) FROM interview_session WHERE user_id=?", Long.class, userId);
        var sessions = store.jdbc().query("SELECT * FROM interview_session WHERE user_id=? ORDER BY created_at DESC LIMIT ? OFFSET ?", store::session, userId, size, (long) page * size);
        var summaries = sessions.stream().map(s -> {
            int answered = store.jdbc().queryForObject("SELECT COUNT(*) FROM interview_question WHERE session_id=? AND answer_text IS NOT NULL", Integer.class, s.id());
            Integer score = s.reportJson() == null ? null : store.json().read(s.reportJson(), Report.class).overallScore();
            return new Summary(s.id(), s.title(), s.tags(), s.difficulty(), s.status(), s.aiMode(), s.questionCount(), answered, score, s.projectName(), s.createdAt(), s.updatedAt());
        }).toList();
        return new Page<>(summaries, total, page, size);
    }
    public Detail submit(String userId, String id, Submit input) {
        tx.executeWithoutResult(txStatus -> {
            var s = store.owned(id, userId, true);
            var questions = store.questions(id);
            var question = questions.stream().filter(q -> q.id().equals(input.questionId)).findFirst().orElseThrow(ApiException::notFound);
            String answer = input.answer.strip();
            if (answer.isBlank()) throw ApiException.badRequest("回答不能为空");
            // 同一提交只允许完全相同的重放；不同请求不能重复推进会话。
            if (input.requestId.equals(question.submissionId()) && answer.equals(question.answer())) return;
            if (s.status() != Status.ACTIVE) throw ApiException.conflict("当前不能提交回答，请等待处理完成");
            var current = questions.stream().filter(q -> q.answer() == null).findFirst().orElseThrow(() -> ApiException.conflict("没有待回答的问题"));
            if (!current.id().equals(question.id())) throw ApiException.conflict("请按顺序回答当前问题");
            if (questions.stream().anyMatch(q -> input.requestId.equals(q.submissionId()))) throw ApiException.conflict("提交编号已被使用");
            store.jdbc().update("UPDATE interview_question SET answer_text=?,submission_id=?,answered_at=? WHERE id=?", answer, input.requestId, store.now(), question.id());
            enqueue(id, "ANSWER", question.id(), Status.EVALUATING);
        });
        return detail(userId, id);
    }
    public Detail finish(String userId, String id) {
        tx.executeWithoutResult(ignored -> {
            var s = store.owned(id, userId, true);
            if (s.status() == Status.REPORT_PENDING || s.status() == Status.COMPLETED) return;
            if (s.status() != Status.ACTIVE) throw ApiException.conflict("请先等待当前步骤完成");
            if (store.questions(id).stream().noneMatch(q -> q.evaluation() != null)) throw ApiException.conflict("请至少完成一题后再生成报告");
            enqueue(id, "REPORT", null, Status.REPORT_PENDING);
        });
        return detail(userId, id);
    }
    public Detail retry(String userId, String id) {
        tx.executeWithoutResult(ignored -> {
            var s = store.owned(id, userId, true);
            if (s.currentJobId() == null) throw ApiException.conflict("没有可以重试的任务");
            var job = store.job(s.currentJobId());
            if (!job.status().equals("FAILED")) throw ApiException.conflict("任务当前不需要重试");
            if (job.attempts() >= 3) throw ApiException.conflict("已达到三次处理上限，请检查模型配置后重新开始面试");
            store.jdbc().update("UPDATE interview_job SET status='PENDING',run_token=NULL,lease_until=NULL WHERE id=?", job.id());
            store.jdbc().update("UPDATE interview_session SET status=?,error_message=NULL,updated_at=? WHERE id=?", workingStatus(job.kind()).name(), store.now(), id);
            store.event(id, "state", Map.of("status", workingStatus(job.kind()), "message", "已安排重试"));
        });
        return detail(userId, id);
    }
    public Detail cancel(String userId, String id) {
        tx.executeWithoutResult(ignored -> {
            var s = store.owned(id, userId, true);
            if (s.status() == Status.COMPLETED) throw ApiException.conflict("已完成的面试不能取消");
            if (s.status() == Status.CANCELLED) return;
            store.jdbc().update("UPDATE interview_session SET status='CANCELLED',current_job_id=NULL,error_message=NULL,updated_at=? WHERE id=?", store.now(), id);
            store.jdbc().update("UPDATE interview_job SET status='DONE' WHERE session_id=? AND status IN ('PENDING','RUNNING')", id);
            store.event(id, "state", Map.of("status", "CANCELLED"));
        });
        return detail(userId, id);
    }
    public Report report(String userId, String id) {
        var s = store.owned(id, userId, false);
        if (s.reportJson() == null) throw ApiException.conflict("报告尚未生成");
        return store.json().read(s.reportJson(), Report.class);
    }
    void enqueue(String sessionId, String kind, String questionId, Status status) {
        String jobId = UUID.randomUUID().toString();
        store.jdbc().update("INSERT INTO interview_job(id,session_id,question_id,kind,status,created_at) VALUES (?,?,?,?,?,?)", jobId, sessionId, questionId, kind, "PENDING", store.now());
        store.jdbc().update("UPDATE interview_session SET current_job_id=?,status=?,error_message=NULL,updated_at=? WHERE id=?", jobId, status.name(), store.now(), sessionId);
        store.event(sessionId, "state", Map.of("status", status));
    }
    static Status workingStatus(String kind) { return switch (kind) { case "PREPARE" -> Status.PREPARING; case "ANSWER" -> Status.EVALUATING; case "REPORT" -> Status.REPORT_PENDING; default -> throw new IllegalArgumentException("Unknown job kind"); }; }
    static Status failedStatus(String kind) { return switch (kind) { case "PREPARE" -> Status.PREPARE_FAILED; case "ANSWER" -> Status.ANSWER_FAILED; case "REPORT" -> Status.REPORT_FAILED; default -> throw new IllegalArgumentException("Unknown job kind"); }; }
}
