package cn.aimeeting.interview;

import cn.aimeeting.ai.AiModels.*;
import cn.aimeeting.catalog.CatalogModels.Rubric;
import cn.aimeeting.project.ProjectModels.ProjectContext;
import java.time.OffsetDateTime;
import java.util.List;

public final class InterviewModels {
    private InterviewModels() {}
    public enum Status { PREPARING, ACTIVE, EVALUATING, REPORT_PENDING, COMPLETED, PREPARE_FAILED, ANSWER_FAILED, REPORT_FAILED, CANCELLED }
    public record Session(String id, String userId, String title, List<String> tags, String difficulty,
                          String resume, int questionCount, boolean followUps, Status status, String aiMode,
                          String currentJobId, String error, String reportJson, String projectId, String projectName,
                          ProjectContext project, OffsetDateTime createdAt, OffsetDateTime updatedAt) {}
    public record Question(String id, String sessionId, String bankId, int ordinal, int mainNumber, String kind,
                           String parentId, String tag, String difficulty, String text, List<Rubric> rubric,
                           String answer, String submissionId, Evaluation evaluation, String sourcePath) {
        public QuestionContext context() { return new QuestionContext(id, text, tag, rubric, sourcePath); }
    }
    public record Job(String id, String sessionId, String questionId, String kind, String status, String runToken, int attempts) {}
    public record Event(long id, String type, String data) {}
    public record Quota(int limit, int used, int remaining, String resetsAt) {}
    public record QuestionView(String id, int ordinal, int mainNumber, String kind, String parentId, String tag,
                               String difficulty, String text, String answer, Evaluation evaluation, List<Rubric> rubric, String sourcePath) {}
    public record Detail(String id, String title, List<String> tags, String difficulty, int questionCount, boolean followUps,
                         Status status, String aiMode, String error, List<QuestionView> questions, String currentQuestionId,
                         long lastEventId, boolean canRetry, String projectId, String projectName,
                         OffsetDateTime createdAt, OffsetDateTime updatedAt) {}
    public record Summary(String id, String title, List<String> tags, String difficulty, Status status, String aiMode,
                          int questionCount, int answeredCount, Integer score, String projectName,
                          OffsetDateTime createdAt, OffsetDateTime updatedAt) {}
    public record Dimension(String tag, int score, int questionCount) {}
    public record ScorePoint(String id, String title, int score, String aiMode, OffsetDateTime createdAt) {}
    public record UserStats(long totalCount, long completedCount, long activeCount, Integer averageScore,
                            List<ScorePoint> recentScores, List<Dimension> skillDimensions) {}
    public record QuestionResult(String id, String text, String kind, int mainNumber, String tag, String answer, String sourcePath,
                                 List<Rubric> rubric, Evaluation evaluation) {}
    public record Report(String interviewId, String title, String source, String projectName, int overallScore, String summary,
                         List<String> strengths, List<String> improvements, List<Dimension> dimensions,
                         List<StudyTask> studyPlan, List<QuestionResult> questions, String scoringRule, OffsetDateTime generatedAt) {}
}
