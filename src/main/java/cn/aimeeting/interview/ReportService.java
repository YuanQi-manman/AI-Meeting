package cn.aimeeting.interview;

import static cn.aimeeting.interview.InterviewModels.*;
import cn.aimeeting.ai.InterviewAi;
import cn.aimeeting.common.Json;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class ReportService {
    private final Json json;
    private final Clock clock;
    public ReportService(Json json, Clock clock) { this.json = json; this.clock = clock; }
    public Report build(Session session, List<Question> all, InterviewAi ai) {
        var answered = all.stream().filter(q -> q.evaluation() != null).toList();
        if (answered.isEmpty()) throw new IllegalStateException("No evaluated answers");
        var mainScores = new LinkedHashMap<Question, Double>();
        for (var q : answered) {
            if (!q.kind().equals("MAIN")) continue;
            var followUp = answered.stream().filter(f -> q.id().equals(f.parentId())).findFirst();
            double score = followUp.map(f -> q.evaluation().score() * 0.7 + f.evaluation().score() * 0.3).orElse((double) q.evaluation().score());
            mainScores.put(q, score);
        }
        int total = (int) Math.round(mainScores.values().stream().mapToDouble(Double::doubleValue).average().orElse(0));
        var dimensions = new ArrayList<Dimension>();
        for (String tag : session.tags()) {
            var scores = mainScores.entrySet().stream().filter(e -> e.getKey().tag().equals(tag)).mapToDouble(Map.Entry::getValue).summaryStatistics();
            if (scores.getCount() > 0) dimensions.add(new Dimension(tag, (int) Math.round(scores.getAverage()), (int) scores.getCount()));
        }
        var compact = answered.stream().map(q -> Map.of("question", q.text(), "tag", q.tag(), "evaluation", q.evaluation())).toList();
        var narrative = ai.summarize(json.write(Map.of("overallScore", total, "dimensions", dimensions, "results", compact)), session.project());
        if (narrative == null || narrative.summary() == null || narrative.summary().isBlank()
                || narrative.studyPlan() == null || narrative.studyPlan().isEmpty()
                || narrative.strengths() == null || narrative.improvements() == null
                || narrative.studyPlan().stream().anyMatch(t -> t == null || t.topic() == null || t.action() == null || !Set.of("HIGH","MEDIUM","LOW").contains(t.priority())))
            throw new IllegalArgumentException("Incomplete report narrative");
        return new Report(session.id(), session.title(), session.aiMode(), session.projectName(), total, narrative.summary(), narrative.strengths(), narrative.improvements(),
                List.copyOf(dimensions), narrative.studyPlan(), answered.stream().map(q -> new QuestionResult(q.id(), q.text(), q.kind(), q.mainNumber(), q.tag(), q.answer(), q.sourcePath(), q.rubric(), q.evaluation())).toList(),
                "仅计算已评分的主问题；有追问时该组为主问题 70% + 追问 30%，再对各主问题组取平均并四舍五入。提前结束时未作答题目不计分；维度按已答主问题分组。", OffsetDateTime.now(clock));
    }
}
