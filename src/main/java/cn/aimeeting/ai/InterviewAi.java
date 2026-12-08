package cn.aimeeting.ai;

import static cn.aimeeting.ai.AiModels.*;
import java.util.List;
import cn.aimeeting.project.ProjectModels.ProjectContext;
import java.util.function.Consumer;

public interface InterviewAi {
    String mode();
    QuestionPlan prepare(List<QuestionContext> questions, String resume);
    default QuestionPlan prepare(List<QuestionContext> questions, String resume, ProjectContext project) { return prepare(questions, resume); }
    EvaluationDraft evaluate(QuestionContext question, String answer);
    default EvaluationDraft evaluate(QuestionContext question, String answer, ProjectContext project) { return evaluate(question, answer); }
    String followUp(QuestionContext question, String answer, Evaluation evaluation, Consumer<String> tokens);
    default String followUp(QuestionContext question, String answer, Evaluation evaluation, Consumer<String> tokens, ProjectContext project) { return followUp(question, answer, evaluation, tokens); }
    ReportNarrative summarize(String evaluatedResults);
    default ReportNarrative summarize(String evaluatedResults, ProjectContext project) { return summarize(evaluatedResults); }
}
