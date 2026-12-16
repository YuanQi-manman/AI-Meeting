package cn.aimeeting.ai;

import static org.assertj.core.api.Assertions.assertThat;

import cn.aimeeting.AppProperties;
import cn.aimeeting.common.Json;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** 显式选择该类并开启开关才会请求模型。常规 Maven 测试不调用外部服务。 */
@EnabledIfSystemProperty(named = "scoring.live", matches = "true")
class LiveScoringBenchmark {
    @Test void evaluateSyntheticAnswers() throws Exception {
        String question = System.getProperty("scoring.question", "concurrency-03");
        int repeats = Integer.parseInt(System.getProperty("scoring.repeats", "1"));
        var selected = ScoringBenchmark.load().stream()
                .filter(e -> "all".equals(question) || e.question().id().equals(question)).toList();
        var config = new AppProperties.Ai("live", required("AI_BASE_URL"), required("AI_MODEL"),
                required("AI_API_KEY"), Integer.parseInt(System.getenv().getOrDefault("AI_TIMEOUT_SECONDS", "60")),
                Boolean.parseBoolean(System.getenv().getOrDefault("AI_SCORING_SCHEMA", "true")));
        var ai = new LangChainInterviewAi(config, new Json(new ObjectMapper()));
        var report = ScoringBenchmark.run(selected, ai, config.model(), repeats);
        ScoringBenchmark.save(report);
        assertThat(report.total().failures()).as("Failed calls, see target/scoring/live.json").isZero();
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing " + name);
        return value;
    }
}
