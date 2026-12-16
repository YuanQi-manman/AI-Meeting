package cn.aimeeting.interview;

import static cn.aimeeting.interview.InterviewModels.*;
import cn.aimeeting.ai.*;
import cn.aimeeting.ai.AiModels.*;
import cn.aimeeting.catalog.CatalogModels.Rubric;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** 任务先随业务事务入库，再异步领取；外部模型调用始终位于数据库事务之外。 */
@Component
public class InterviewJobRunner {
    private static final Logger log = LoggerFactory.getLogger(InterviewJobRunner.class);
    private final InterviewStore store;
    private final InterviewService service;
    private final ReportService reports;
    private final InterviewAi configuredAi;
    private final InterviewAi demo = new DemoInterviewAi();
    private final EvaluationGuard guard;
    private final TransactionTemplate tx;
    private final Semaphore slots = new Semaphore(4);
    private final ExecutorService workers = Executors.newFixedThreadPool(4);
    public InterviewJobRunner(InterviewStore store, InterviewService service, ReportService reports, InterviewAi ai, EvaluationGuard guard, TransactionTemplate tx) {
        this.store = store; this.service = service; this.reports = reports; this.configuredAi = ai; this.guard = guard; this.tx = tx;
    }
    @Scheduled(fixedDelayString="${app.job-poll-ms:1000}", initialDelayString="${app.job-initial-delay-ms:1000}")
    public void poll() {
        recoverExpired();
        var ids = store.jdbc().queryForList("SELECT id FROM interview_job WHERE status='PENDING' ORDER BY created_at LIMIT 8", String.class);
        for (String id : ids) {
            if (!slots.tryAcquire()) break;
            String token = UUID.randomUUID().toString();
            boolean dispatched = false;
            try {
                int claimed = store.jdbc().update("""
                        UPDATE interview_job SET status='RUNNING',run_token=?,lease_until=?,attempts=attempts+1
                        WHERE id=? AND status='PENDING'
                        """, token, store.now().plusMinutes(4), id);
                if (claimed == 0) continue;
                workers.execute(() -> runClaimed(id, token));
                dispatched = true;
            } catch (RejectedExecutionException ex) {
                store.jdbc().update("""
                        UPDATE interview_job SET status='PENDING',run_token=NULL,lease_until=NULL,attempts=attempts-1
                        WHERE id=? AND status='RUNNING' AND run_token=?
                        """, id, token);
            } finally {
                if (!dispatched) slots.release();
            }
        }
    }
    private void runClaimed(String id, String token) {
        try {
            var job = store.job(id);
            if ("RUNNING".equals(job.status()) && token.equals(job.runToken())) run(job);
        } finally {
            slots.release();
        }
    }
    void run(Job job) {
        try {
            var session = store.get(job.sessionId());
            if (!Objects.equals(session.currentJobId(), job.id())) return;
            InterviewAi ai = configuredAi.mode().equals(session.aiMode()) ? configuredAi : demo;
            if (!ai.mode().equals(session.aiMode())) throw new IllegalStateException("AI mode differs from session");
            switch (job.kind()) {
                case "PREPARE" -> prepare(job, session, ai);
                case "ANSWER" -> answer(job, session, ai);
                case "REPORT" -> report(job, session, ai);
                default -> throw new IllegalStateException("Unknown job");
            }
        } catch (Exception ex) {
            log.warn("Job {} ({}) failed: {}", job.id(), job.kind(), ex.getClass().getSimpleName());
            fail(job);
        }
    }
    private void prepare(Job job, Session s, InterviewAi ai) {
        progress(job, "正在检索题库并准备面试问题");
        var questions = store.questions(s.id());
        var plan = ai.prepare(questions.stream().map(Question::context).toList(), s.resume(), s.project());
        if (plan == null || plan.questions() == null || plan.questions().size() != questions.size()) throw new IllegalArgumentException("Invalid question plan");
        Map<String, String> texts = new HashMap<>();
        Map<String, String> paths = new HashMap<>();
        Set<String> allowedPaths = s.project() == null ? Set.of() : s.project().files().stream().map(f -> f.path()).collect(java.util.stream.Collectors.toSet());
        for (var q : plan.questions()) {
            if (q == null || q.text() == null || q.text().length() < 10 || q.text().length() > 1200 || texts.put(q.id(), q.text()) != null)
                throw new IllegalArgumentException("Invalid question draft");
            if (q.sourcePath() != null && (!allowedPaths.contains(q.sourcePath()) || paths.put(q.id(), q.sourcePath()) != null)) throw new IllegalArgumentException("Invalid project source path");
        }
        if (!texts.keySet().equals(new HashSet<>(questions.stream().map(Question::id).toList()))) throw new IllegalArgumentException("Question ids changed");
        complete(job, ignored -> {
            texts.forEach((id, text) -> store.jdbc().update("UPDATE interview_question SET question_text=?,source_path=? WHERE id=?", text, paths.get(id), id));
            activate(s.id());
        });
    }
    private void answer(Job job, Session s, InterviewAi ai) {
        var question = store.questions(s.id()).stream().filter(q -> q.id().equals(job.questionId())).findFirst().orElseThrow();
        var evaluation = question.evaluation() != null ? question.evaluation() : evaluate(job, s, question, ai);
        boolean needsFollowUp = s.followUps() && question.kind().equals("MAIN") && evaluation.score() < 80 && question.answer().length() >= 20;
        String followUpText = null;
        List<Rubric> followUpRubric = List.of();
        if (needsFollowUp) {
            // 追问是第二次外部调用。先持久化已校验的评分，重试时只补追问。
            if (question.evaluation() == null && !saveScoreBeforeFollowUp(job, evaluation)) return;
            progress(job, "正在根据回答中的薄弱点组织追问");
            var missed = question.rubric().stream().filter(r -> evaluation.criteria().stream().anyMatch(c -> c.rubricId().equals(r.id()) && c.score() < r.weight())).toList();
            var normalized = new ArrayList<Rubric>();
            for (int i = 0; i < missed.size(); i++) {
                var r = missed.get(i);
                normalized.add(new Rubric(r.id(), r.point(), 100 / missed.size() + (i < 100 % missed.size() ? 1 : 0), r.keywords()));
            }
            followUpRubric = List.copyOf(normalized);
            var context = new QuestionContext(question.id(), question.text(), question.tag(), followUpRubric, question.sourcePath());
            var buffer = new StringBuilder();
            Consumer<String> tokens = token -> {
                synchronized (buffer) {
                    if (buffer.length() > 2400) return;
                    buffer.append(token);
                    if (buffer.length() >= 24) {
                        tokenEvent(job, buffer.toString()); buffer.setLength(0);
                    }
                }
            };
            followUpText = ai.followUp(context, question.answer(), evaluation, tokens, s.project());
            synchronized (buffer) { if (!buffer.isEmpty()) tokenEvent(job, buffer.toString()); }
            if (followUpText == null || followUpText.isBlank() || followUpText.length() > 1200) throw new IllegalArgumentException("Invalid follow-up text");
        }
        String finalText = followUpText;
        var finalRubric = followUpRubric;
        complete(job, ignored -> {
            if (!needsFollowUp) saveScore(job, evaluation);
            if (finalText != null) store.insertQuestion(UUID.randomUUID().toString(), s, question.bankId(), question.ordinal() + 1, question.mainNumber(), "FOLLOW_UP", question.id(), question.tag(), question.difficulty(), finalText, finalRubric, question.sourcePath());
            if (store.questions(s.id()).stream().noneMatch(q -> q.answer() == null)) service.enqueue(s.id(), "REPORT", null, Status.REPORT_PENDING);
            else activate(s.id());
        });
    }
    private Evaluation evaluate(Job job, Session session, Question question, InterviewAi ai) {
        progress(job, "正在对照评分要点评估回答并校验引用");
        var draft = ai.evaluate(question.context(), question.answer(), session.project());
        return guard.validate(question.rubric(), question.answer(), draft, ai.mode());
    }

    private boolean saveScoreBeforeFollowUp(Job job, Evaluation evaluation) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            var session = store.lock(job.sessionId());
            if (!current(job, session)) return false;
            saveScore(job, evaluation);
            return true;
        }));
    }

    private void saveScore(Job job, Evaluation evaluation) {
        store.jdbc().update("UPDATE interview_question SET evaluation_json=? WHERE id=?",
                store.json().write(evaluation), job.questionId());
    }

    private void report(Job job, Session s, InterviewAi ai) {
        progress(job, "正在汇总逐题证据并生成学习计划");
        Report report = reports.build(s, store.questions(s.id()), ai);
        complete(job, ignored -> {
            store.jdbc().update("UPDATE interview_session SET status='COMPLETED',report_json=?,overall_score=?,current_job_id=NULL,error_message=NULL,updated_at=? WHERE id=?",
                    store.json().write(report), report.overallScore(), store.now(), s.id());
            store.event(s.id(), "state", Map.of("status", "COMPLETED"));
        });
    }
    private void activate(String id) {
        store.jdbc().update("UPDATE interview_session SET status='ACTIVE',current_job_id=NULL,error_message=NULL,updated_at=? WHERE id=?", store.now(), id);
        store.event(id, "state", Map.of("status", "ACTIVE"));
    }
    private void complete(Job job, Consumer<Session> action) {
        tx.executeWithoutResult(ignored -> {
            var s = store.lock(job.sessionId());
            if (!current(job, s)) return;
            action.accept(s);
            store.jdbc().update("UPDATE interview_job SET status='DONE',lease_until=NULL WHERE id=? AND run_token=?", job.id(), job.runToken());
        });
    }
    private boolean current(Job job, Session s) {
        if (!Objects.equals(s.currentJobId(), job.id())) return false;
        var actual = store.job(job.id());
        return actual.status().equals("RUNNING") && Objects.equals(actual.runToken(), job.runToken());
    }
    private void progress(Job job, String message) {
        if (current(job, store.get(job.sessionId()))) store.event(job.sessionId(), "progress", Map.of("message", message, "jobId", job.id()));
    }
    private void tokenEvent(Job job, String text) {
        if (current(job, store.get(job.sessionId()))) store.event(job.sessionId(), "token", Map.of("text", text, "jobId", job.id()));
    }
    private void fail(Job job) {
        tx.executeWithoutResult(ignored -> {
            var s = store.lock(job.sessionId());
            if (!current(job, s)) return;
            boolean scored = "ANSWER".equals(job.kind()) && store.questions(s.id()).stream()
                    .anyMatch(q -> q.id().equals(job.questionId()) && q.evaluation() != null);
            String message = scored
                    ? "本题评分已保存，追问生成失败。重试时只会重新生成追问。"
                    : "处理失败。请检查模型接口、密钥、额度、网络及结构化输出兼容性后重试；已提交的回答已保存。每个任务最多处理三次。";
            store.jdbc().update("UPDATE interview_job SET status='FAILED',lease_until=NULL WHERE id=?", job.id());
            store.jdbc().update("UPDATE interview_session SET status=?,error_message=?,updated_at=? WHERE id=?", InterviewService.failedStatus(job.kind()).name(), message, store.now(), s.id());
            store.event(s.id(), "state", Map.of("status", InterviewService.failedStatus(job.kind()), "message", message));
        });
    }
    private void recoverExpired() {
        for (var old : store.expiredJobs()) {
            if (old.attempts() >= 3) { fail(old); continue; }
            tx.executeWithoutResult(ignored -> {
                var s = store.lock(old.sessionId());
                if (!current(old, s)) return;
                int changed = store.jdbc().update("UPDATE interview_job SET status='PENDING',run_token=NULL,lease_until=NULL WHERE id=? AND run_token=? AND lease_until<?", old.id(), old.runToken(), store.now());
                if (changed > 0) store.event(s.id(), "progress", Map.of("message", "检测到中断任务，正在恢复处理"));
            });
        }
    }
    @PreDestroy void shutdown() {
        workers.shutdown();
        try { if (!workers.awaitTermination(10, TimeUnit.SECONDS)) workers.shutdownNow(); }
        catch (InterruptedException e) { workers.shutdownNow(); Thread.currentThread().interrupt(); }
    }
}
