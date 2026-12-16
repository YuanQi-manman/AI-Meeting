package cn.aimeeting.ai;

import static cn.aimeeting.ai.AiModels.*;
import cn.aimeeting.catalog.CatalogModels.Rubric;
import java.util.*;
import org.springframework.stereotype.Component;

/** 分数由服务端求和；任何非原文引用都不能支持正向得分。 */
@Component
public class EvaluationGuard {
    public Evaluation validate(List<Rubric> rubric, String answer, EvaluationDraft draft, String source) {
        if (draft == null || draft.criteria() == null || draft.criteria().isEmpty() || draft.summary() == null || draft.summary().isBlank())
            throw new IllegalArgumentException("Model returned incomplete evaluation");
        var supplied = new HashMap<String, CriterionScore>();
        for (var c : draft.criteria()) {
            if (c == null || c.rubricId() == null || supplied.put(c.rubricId(), c) != null)
                throw new IllegalArgumentException("Duplicate or missing rubric id");
            if (rubric.stream().noneMatch(r -> r.id().equals(c.rubricId())))
                throw new IllegalArgumentException("Unknown rubric id");
        }
        var warnings = new ArrayList<String>();
        var checked = new ArrayList<CriterionScore>();
        var original = new AnswerEvidence(rubric, answer);
        for (Rubric r : rubric) {
            var c = supplied.get(r.id());
            int score = c == null ? 0 : Math.clamp(c.score(), 0, r.weight());
            String evidence = c == null || c.evidence() == null ? "" : c.evidence().strip();
            String comment = c == null ? "模型未评价此要点，按未覆盖处理" : safe(c.comment(), 1200);
            if (c == null) warnings.add(r.point() + "：模型遗漏该要点，已按 0 分处理");
            else if (score != c.score()) warnings.add(r.point() + "：模型分值超出权重范围，已修正为 " + score);
            if (score > 0) {
                String rejection = original.rejection(evidence);
                if (rejection != null) {
                    warnings.add(r.point() + "：" + rejection + "，已取消该项得分");
                    evidence = "";
                    score = 0;
                    comment = rejection + "，请人工复核";
                }
            } else if (!evidence.isEmpty() && !answer.contains(evidence)) {
                warnings.add(r.point() + "：已移除与原文不符的引用");
                evidence = "";
            }
            checked.add(new CriterionScore(r.id(), score, evidence, comment));
        }
        boolean corrected = !warnings.isEmpty();
        if ("demo".equals(source)) warnings.add("演示模式按句匹配术语及部分同义表达，无法可靠判断语义与理解深度，分数仅供体验。");
        else warnings.add("程序已核验引文出自回答，但不能据此保证模型的理解与评分正确，请结合原文复核。");
        // 评分被纠正后，原始总结可能仍在夸奖已经作废的证据。
        String summary = corrected ? "部分评分或引文未通过校验，请查看各项说明并结合原文复核。" : safe(draft.summary(), 2000);
        return new Evaluation(checked.stream().mapToInt(CriterionScore::score).sum(), summary, List.copyOf(checked),
                corrected ? List.of() : clean(draft.strengths()), corrected ? List.of() : clean(draft.improvements()),
                List.copyOf(warnings), source);
    }
    private String safe(String s, int max) { return s == null ? "" : s.substring(0, Math.min(s.length(), max)); }
    private List<String> clean(List<String> values) { return values == null ? List.of() : values.stream().filter(Objects::nonNull).limit(8).map(v -> safe(v, 1000)).toList(); }
}
