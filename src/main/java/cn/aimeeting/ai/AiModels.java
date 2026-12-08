package cn.aimeeting.ai;

import cn.aimeeting.catalog.CatalogModels.Rubric;
import java.util.List;

public final class AiModels {
    private AiModels() {}
    public record CriterionScore(String rubricId, int score, String evidence, String comment) {}
    public record EvaluationDraft(String summary, List<CriterionScore> criteria, List<String> strengths, List<String> improvements) {}
    public record Evaluation(int score, String summary, List<CriterionScore> criteria, List<String> strengths,
                             List<String> improvements, List<String> warnings, String source) {}
    public record PersonalizedQuestion(String id, String text, String sourcePath) {
        public PersonalizedQuestion(String id, String text) { this(id, text, null); }
    }
    public record QuestionPlan(List<PersonalizedQuestion> questions) {}
    public record StudyTask(String topic, String action, String priority) {}
    public record ReportNarrative(String summary, List<String> strengths, List<String> improvements, List<StudyTask> studyPlan) {}
    public record QuestionContext(String id, String text, String tag, List<Rubric> rubric, String sourcePath) {
        public QuestionContext(String id, String text, String tag, List<Rubric> rubric) { this(id, text, tag, rubric, null); }
    }
}
