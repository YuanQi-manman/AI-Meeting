package cn.aimeeting.ai;

import static cn.aimeeting.ai.AiModels.*;
import java.util.*;
import java.util.function.Consumer;
import cn.aimeeting.project.ProjectModels.ProjectContext;

public class DemoInterviewAi implements InterviewAi {
    public String mode() { return "demo"; }
    public QuestionPlan prepare(List<QuestionContext> questions, String resume) {
        return new QuestionPlan(questions.stream().map(q -> new PersonalizedQuestion(q.id(),
                (resume.isBlank() ? "" : "结合你的项目经历，") + q.text())).toList());
    }
    @Override public QuestionPlan prepare(List<QuestionContext> questions, String resume, ProjectContext project) {
        if (project == null || project.files().isEmpty()) return prepare(questions, resume);
        var codeFiles = project.files().stream()
                .filter(f -> f.path().endsWith(".java") || f.path().endsWith(".kt") || f.path().endsWith(".go") || f.path().endsWith(".py") || f.path().endsWith(".ts") || f.path().endsWith(".js"))
                .toList();
        var pool = codeFiles.isEmpty() ? project.files() : codeFiles;
        var out = new ArrayList<PersonalizedQuestion>(questions.size());
        for (int i = 0; i < questions.size(); i++) {
            var q = questions.get(i);
            String source = pickRelevantFile(pool, q, i);
            String hint = "结合项目「" + project.name() + "」（参考 " + source + "）中的实现，";
            out.add(new PersonalizedQuestion(q.id(), hint + q.text(), source));
        }
        return new QuestionPlan(out);
    }
    private String pickRelevantFile(List<cn.aimeeting.project.ProjectModels.ProjectFile> pool, QuestionContext q, int index) {
        var keywords = q.rubric().stream().flatMap(r -> r.keywords().stream()).map(k -> k.toLowerCase(Locale.ROOT)).toList();
        return pool.stream()
                .max(Comparator.comparingInt(f -> {
                    String text = (f.path() + "\n" + f.content()).toLowerCase(Locale.ROOT);
                    int hits = 0;
                    for (String k : keywords) if (text.contains(k)) hits++;
                    return hits;
                }))
                .filter(f -> {
                    String text = (f.path() + "\n" + f.content()).toLowerCase(Locale.ROOT);
                    return keywords.stream().anyMatch(text::contains);
                })
                .map(cn.aimeeting.project.ProjectModels.ProjectFile::path)
                .orElse(pool.get(index % pool.size()).path());
    }
    public EvaluationDraft evaluate(QuestionContext question, String answer) {
        String lower = answer.toLowerCase(Locale.ROOT);
        var scores = new ArrayList<CriterionScore>();
        var strengths = new ArrayList<String>();
        var improvements = new ArrayList<String>();
        for (var r : question.rubric()) {
            var hits = r.keywords().stream().filter(k -> lower.contains(k.toLowerCase(Locale.ROOT))).toList();
            int score = hits.isEmpty() ? 0 : (int) Math.round((double) hits.size() / r.keywords().size() * r.weight());
            String quote = "";
            if (!hits.isEmpty()) {
                int at = lower.indexOf(hits.getFirst().toLowerCase(Locale.ROOT));
                quote = answer.substring(Math.max(0, at - 35), Math.min(answer.length(), at + hits.getFirst().length() + 75));
                strengths.add("检测到与「" + r.point() + "」相关的关键词：" + String.join("、", hits));
            }
            if (score < r.weight()) improvements.add("补充「" + r.point() + "」的机制、边界和具体例子");
            scores.add(new CriterionScore(r.id(), score, quote, hits.isEmpty() ? "未检索到本要点关键词，不代表回答必然错误" : "按关键词覆盖比例计分，请结合原文复核"));
        }
        return new EvaluationDraft("已按题目的 " + scores.size() + " 个评分要点完成规则演示。建议用“原理 → 场景 → 边界 → 例子”组织回答。", scores, strengths, improvements);
    }
    public String followUp(QuestionContext question, String answer, Evaluation evaluation, Consumer<String> tokens) {
        String result = "我们再深入一点：请围绕「" + String.join("、", question.rubric().stream().map(r -> r.point()).toList())
                + "」补充说明，给出一个具体项目例子，并解释可能出现的错误和你的处理方式。";
        for (int i = 0; i < result.length(); i += 10) tokens.accept(result.substring(i, Math.min(result.length(), i + 10)));
        return result;
    }
    @Override public String followUp(QuestionContext question, String answer, Evaluation evaluation, Consumer<String> tokens, ProjectContext project) {
        String result = project == null ? "我们再深入一点：请围绕「" + String.join("、", question.rubric().stream().map(r -> r.point()).toList()) +
                "」补充说明，给出一个具体项目例子，并解释可能出现的错误和你的处理方式。" : "请结合项目「" + project.name() + "」中的具体文件和实现，" +
                "围绕「" + String.join("、", question.rubric().stream().map(r -> r.point()).toList()) + "」补充说明，并解释你的设计取舍和边界。";
        for (int i = 0; i < result.length(); i += 10) tokens.accept(result.substring(i, Math.min(result.length(), i + 10)));
        return result;
    }
    public ReportNarrative summarize(String results) {
        return new ReportNarrative("本次面试已完成。这是一份规则演示报告，分数来自关键词覆盖，不构成对技术能力的可靠判断。请重点查看逐题原文、评分要点和可验证的引用。",
                List.of("已留下可回顾的逐题回答与评分证据"),
                List.of("优先复盘低分要点，补充原理、适用条件与项目例子", "使用真实模型或邀请同伴复核，避免把关键词命中等同于理解"),
                List.of(new StudyTask("概念复盘", "选择报告中最低分的两个要点，查阅官方文档并各写一段自己的解释", "HIGH"),
                        new StudyTask("动手验证", "为薄弱点编写一个最小 Java 示例，记录运行结果与边界情况", "HIGH"),
                        new StudyTask("再次表达", "隔天重新回答相同问题，对比原回答是否补齐了原理和实际例子", "MEDIUM")));
    }
}
