package cn.aimeeting.ai;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class ScoringBenchmarkTest {
    @Test void longerKeywordListsDoNotGetFullCreditFromTwoMatches() {
        var rubric = new cn.aimeeting.catalog.CatalogModels.Rubric("r", "消息处理", 100,
                List.of("异步", "缓冲", "解耦", "削峰"));
        var question = new AiModels.QuestionContext("example", "说明引入消息队列的好处", "mq", List.of(rubric));
        var demo = new DemoInterviewAi();
        assertThat(demo.evaluate(question, "使用异步方式处理任务。").criteria().getFirst().score()).isEqualTo(25);
        assertThat(demo.evaluate(question, "异步处理能缓冲请求。").criteria().getFirst().score()).isEqualTo(50);
        assertThat(demo.evaluate(question, "异步处理能缓冲请求并削峰。").criteria().getFirst().score()).isEqualTo(100);
    }

    @Test void offlineRegression() throws Exception {
        var examples = ScoringBenchmark.load();
        assertThat(examples).hasSizeGreaterThanOrEqualTo(90);
        assertThat(examples.stream().map(e -> e.question().id()).distinct()).hasSizeGreaterThanOrEqualTo(18);
        assertThat(examples.stream().map(e -> e.question().tag()).distinct()).hasSize(9);
        var report = ScoringBenchmark.run(examples, new DemoInterviewAi(), "demo", 3);
        ScoringBenchmark.save(report);
        var m = report.total();
        assertThat(m.failures()).isZero();
        assertThat(m.repeatedCases()).isEqualTo(examples.size());
        assertThat(m.maxSpread()).isZero();
        var regression = report.bySplit().get("regression");
        assertThat(regression.repeatedCases()).isGreaterThanOrEqualTo(72);
        assertThat(regression.falseHigh()).isZero();
        assertThat(regression.mae()).isLessThan(20);
        assertThat(report.bySplit().get("audit").repeatedCases()).isGreaterThanOrEqualTo(18);
        assertThat(report.byKind().get("keywords").mae()).isZero();
        assertThat(report.byKind().get("correct").mae()).isLessThan(20);
        assertThat(m.strongHigh()).isGreaterThanOrEqualTo((int) Math.ceil(0.75 * m.strongTargets()));
        assertThat(m.mae()).isLessThan(25);
        assertThat(report.results()).filteredOn(r -> r.id().equals("concurrency-03/wrong"))
                .isNotEmpty().allMatch(r -> r.score() == 0);
        assertThat(report.results()).filteredOn(r -> r.id().equals("concurrency-03/correct"))
                .isNotEmpty().allMatch(r -> r.score() == 100);
    }

    @Test void failuresAreSeparateFromGradesAndSingleRunsHaveNoStabilityEstimate() throws Exception {
        var ai = mock(InterviewAi.class);
        when(ai.mode()).thenReturn("live");
        when(ai.evaluate(any(), anyString(), isNull())).thenThrow(new IllegalArgumentException("provider error"));
        var example = List.of(ScoringBenchmark.load().getFirst());
        var m = ScoringBenchmark.run(example, ai, "stub", 1).total();
        assertThat(m.failures()).isOne();
        assertThat(m.mae()).isNull();
        assertThat(m.criterionMae()).isNull();
        assertThat(m.maxSpread()).isNull();
        assertThat(m.strongTargets()).isZero();
        assertThatThrownBy(() -> ScoringBenchmark.run(example, ai, "stub", 0)).isInstanceOf(IllegalArgumentException.class);
        verify(ai, times(1)).evaluate(any(), anyString(), isNull());
    }
}
