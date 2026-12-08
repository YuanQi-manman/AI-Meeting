package cn.aimeeting.ai;

import static cn.aimeeting.ai.AiModels.*;
import cn.aimeeting.catalog.CatalogModels.Rubric;
import java.util.*;
import org.springframework.stereotype.Component;

/** 分数由服务端求和；任何非原文引用都不能支持正向得分。 */
@Component
public class EvaluationGuard {
    public Evaluation validate(List<Rubric> rubric, String answer, EvaluationDraft draft, String source) {
        if (draft == null || draft.criteria() == null || draft.criteria().isEmpty() || draft.summary() == null)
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
        for (Rubric r : rubric) {
            var c = supplied.get(r.id());
            int score = c == null ? 0 : Math.clamp(c.score(), 0, r.weight());
            String evidence = c == null || c.evidence() == null ? "" : c.evidence().strip();
            String comment = c == null ? "模型未评价此要点，按未覆盖处理" : safe(c.comment(), 1200);
            if (!evidence.isEmpty() && !answer.contains(evidence)) {
                warnings.add(r.point() + "：引用与回答原文不符，已清空引用并取消该项得分");
                evidence = ""; score = 0; comment = "引用校验未通过，请人工复核";
            }
            if (score > 0 && evidence.isEmpty()) {
                warnings.add(r.point() + "：缺少原文依据，已取消该项得分"); score = 0;
            }
            checked.add(new CriterionScore(r.id(), score, evidence, comment));
        }
        if ("demo".equals(source)) warnings.add("演示模式只匹配关键词，不能判断否定、逻辑正确性或理解深度；得分仅用于体验流程。");
        else warnings.add("程序已核验引文出自回答，但不能据此保证模型的理解与评分正确，请结合原文复核。");
        return new Evaluation(checked.stream().mapToInt(CriterionScore::score).sum(), safe(draft.summary(), 2000),
                List.copyOf(checked), clean(draft.strengths()), clean(draft.improvements()), List.copyOf(warnings), source);
    }
    private String safe(String s, int max) { return s == null ? "" : s.substring(0, Math.min(s.length(), max)); }
    private List<String> clean(List<String> values) { return values == null ? List.of() : values.stream().filter(Objects::nonNull).limit(8).map(v -> safe(v, 1000)).toList(); }
}
